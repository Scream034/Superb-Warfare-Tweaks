package com.paralax.sbwtweaks.artillery;

import com.paralax.sbwtweaks.SbwTweaks;
import com.paralax.sbwtweaks.artillery.StrikeNbtReader.LockMode;
import com.paralax.sbwtweaks.artillery.StrikeNbtReader.ParsedStrike;
import com.paralax.sbwtweaks.artillery.StrikeTracker.BarrageStatus;
import com.paralax.sbwtweaks.artillery.pattern.StrikeConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Non-stackable hold-to-activate artillery strike controller with
 * limited uses, durability bar, and detailed tooltip.
 *
 * <h2>Interaction flow</h2>
 * <ol>
 *   <li>Player holds RMB → charge begins (bow-pull animation).</li>
 *   <li>After {@code charge_ticks} → strike fires if uses remain.</li>
 *   <li>Release RMB early → charge cancelled.</li>
 *   <li>Hold RMB on active barrage → cancel charge (if allowed by
 *       {@code cancel_after_percent}).</li>
 * </ol>
 *
 * <h2>Anti-auto-transition</h2>
 * <p>A 10-tick cooldown is applied after each successful action to force
 * the player to release and re-press RMB.</p>
 *
 * <h2>Uses system</h2>
 * <p>If {@code max_uses > 0}, each successful fire decrements {@code uses_left}.
 * When exhausted the item stays in inventory but cannot fire. Refilled via
 * {@code /sbwtweaks reload}.</p>
 */
public class StrikeDesignatorItem extends Item {

    private static final double MAX_AIM_DISTANCE = 300.0;
    private static final int MAX_USE_DURATION = 72000;
    private static final int TRANSITION_COOLDOWN = 10;

    public StrikeDesignatorItem() {
        super(new Item.Properties().stacksTo(1));
    }

    // -------------------------------------------------------------------------
    // Durability bar — shows uses_left / max_uses
    // -------------------------------------------------------------------------

    /**
     * Shows the durability bar when the item has limited uses.
     */
    @Override
    public boolean isBarVisible(@Nonnull ItemStack stack) {
        ParsedStrike p = StrikeNbtReader.read(stack);
        return p != null && p.maxUses() > 0;
    }

    /**
     * Returns the bar width proportional to remaining uses.
     * Full bar = all uses available. Empty bar = exhausted.
     */
    @Override
    public int getBarWidth(@Nonnull ItemStack stack) {
        ParsedStrike p = StrikeNbtReader.read(stack);
        if (p == null || p.maxUses() <= 0) return 13;
        return Math.round(13.0f * p.usesLeft() / p.maxUses());
    }

    /**
     * Returns the bar color: green when full, red when low/empty.
     */
    @Override
    public int getBarColor(@Nonnull ItemStack stack) {
        ParsedStrike p = StrikeNbtReader.read(stack);
        if (p == null || p.maxUses() <= 0) return 0x00FF00;
        float ratio = (float) p.usesLeft() / p.maxUses();
        if (ratio > 0.5f) return 0x00FF00;  // green
        if (ratio > 0.25f) return 0xFFFF00; // yellow
        return 0xFF0000;                     // red
    }

    // -------------------------------------------------------------------------
    // Tooltip — shows all parameters and live status
    // -------------------------------------------------------------------------

    /**
     * Appends detailed configuration, usage info, and live barrage status
     * to the item tooltip shown when hovering in inventory.
     */
    @Override
    public void appendHoverText(
            @Nonnull ItemStack stack,
            @Nullable Level level,
            @Nonnull List<Component> tooltip,
            @Nonnull TooltipFlag flag) {

        ParsedStrike p = StrikeNbtReader.read(stack);
        if (p == null) {
            tooltip.add(Component.translatable("sbwtweaks.tooltip.not_configured")
                    .withStyle(ChatFormatting.GRAY));
            return;
        }

        StrikeConfig cfg = p.config();

        // --- Strike parameters ---
        tooltip.add(Component.translatable("sbwtweaks.tooltip.shells", cfg.shellCount())
                .withStyle(ChatFormatting.RED));
        tooltip.add(Component.translatable("sbwtweaks.tooltip.spread", (int) cfg.spread())
                .withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.translatable("sbwtweaks.tooltip.interval", p.interval() / 20.0)
                .withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("sbwtweaks.tooltip.pattern", cfg.pattern().displayName)
                .withStyle(ChatFormatting.GREEN));

        // --- Timing ---
        tooltip.add(Component.translatable("sbwtweaks.tooltip.charge", p.chargeTicks() / 20.0)
                .withStyle(ChatFormatting.YELLOW));
        if (p.cancelTicks() > 0) {
            tooltip.add(Component.translatable("sbwtweaks.tooltip.cancel", p.cancelTicks() / 20.0)
                    .withStyle(ChatFormatting.YELLOW));
        }
        if (p.cancelAfterPercent() > 0) {
            tooltip.add(Component.translatable("sbwtweaks.tooltip.cancel_after", p.cancelAfterPercent())
                    .withStyle(ChatFormatting.DARK_PURPLE));
        }
        if (p.cooldown() > 0) {
            tooltip.add(Component.translatable("sbwtweaks.tooltip.cooldown", p.cooldown() / 20.0)
                    .withStyle(ChatFormatting.GRAY));
        }
        if (!p.allowMovement()) {
            tooltip.add(Component.translatable("sbwtweaks.tooltip.no_movement")
                    .withStyle(ChatFormatting.DARK_RED));
        }

        // --- Uses ---
        if (p.maxUses() > 0) {
            tooltip.add(Component.literal(""));
            ChatFormatting usesColor = p.usesLeft() > 0 ? ChatFormatting.GREEN : ChatFormatting.RED;
            tooltip.add(Component.translatable("sbwtweaks.tooltip.uses", p.usesLeft(), p.maxUses())
                    .withStyle(usesColor, ChatFormatting.BOLD));
        }

        // --- Live status ---
        UUID strikeUUID = p.strikeUUID();
        long tick = ArtilleryStrikeHandler.getServerTick();

        tooltip.add(Component.literal(""));
        if (p.isExhausted()) {
            tooltip.add(Component.translatable("sbwtweaks.tooltip.status.exhausted")
                    .withStyle(ChatFormatting.DARK_RED, ChatFormatting.BOLD));
        } else if (StrikeTracker.isActive(strikeUUID)) {
            Optional<BarrageStatus> st = StrikeTracker.getStatus(strikeUUID, tick);
            if (st.isPresent()) {
                BarrageStatus s = st.get();
                tooltip.add(Component.translatable("sbwtweaks.tooltip.status.active",
                                s.shellsRemaining(), s.totalShells(), s.estimatedSecondsRemaining())
                        .withStyle(ChatFormatting.RED, ChatFormatting.BOLD));
            }
        } else if (StrikeCooldownTracker.isOnCooldown(strikeUUID, tick)) {
            int sec = StrikeCooldownTracker.getRemainingSeconds(strikeUUID, tick);
            tooltip.add(Component.translatable("sbwtweaks.tooltip.status.cooldown", sec)
                    .withStyle(ChatFormatting.GRAY));
        } else {
            tooltip.add(Component.translatable("sbwtweaks.tooltip.status.ready")
                    .withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD));
        }

        // --- UUID (for /sbwtweaks reload targeting) ---
        tooltip.add(Component.literal(""));
        tooltip.add(Component.translatable("sbwtweaks.tooltip.uuid",
                        StrikeNbtReader.shortUUID(strikeUUID))
                .withStyle(ChatFormatting.DARK_GRAY));
    }

    // -------------------------------------------------------------------------
    // Hold-to-use mechanics
    // -------------------------------------------------------------------------

    /**
     * Called when player presses RMB. Validates state and begins use action.
     */
    @Override
    @Nonnull
    public InteractionResultHolder<ItemStack> use(
            @Nonnull Level level,
            @Nonnull Player player,
            @Nonnull InteractionHand hand) {

        ItemStack stack = player.getItemInHand(hand);

        if (level.isClientSide()) {
            player.startUsingItem(hand);
            return InteractionResultHolder.consume(stack);
        }

        // Prevent auto-transition between actions
        if (player.getCooldowns().isOnCooldown(this)) {
            return InteractionResultHolder.fail(stack);
        }

        ParsedStrike parsed = StrikeNbtReader.read(stack);
        if (parsed == null) {
            player.displayClientMessage(
                    Component.translatable("sbwtweaks.strike.invalid_nbt")
                            .withStyle(ChatFormatting.RED), true);
            return InteractionResultHolder.fail(stack);
        }

        UUID strikeUUID = parsed.strikeUUID();
        boolean barrageActive = StrikeTracker.isActive(strikeUUID);
        long tick = ArtilleryStrikeHandler.getServerTick();

        // --- Exhausted ---
        if (parsed.isExhausted()) {
            player.displayClientMessage(
                    Component.translatable("sbwtweaks.strike.exhausted")
                            .withStyle(ChatFormatting.DARK_RED), true);
            return InteractionResultHolder.fail(stack);
        }

        // --- Active barrage: attempt cancel ---
        if (barrageActive) {
            if (parsed.cancelTicks() <= 0) {
                sendBlockedBarrage(player, strikeUUID);
                return InteractionResultHolder.fail(stack);
            }

            // Check cancel_after_percent threshold
            if (parsed.cancelAfterPercent() > 0) {
                Optional<BarrageStatus> stOpt = StrikeTracker.getStatus(strikeUUID, tick);
                if (stOpt.isPresent()) {
                    int donePct = (stOpt.get().shellsProcessed() * 100) / stOpt.get().totalShells();
                    if (donePct < parsed.cancelAfterPercent()) {
                        player.displayClientMessage(
                                Component.translatable("sbwtweaks.strike.cancel_too_early",
                                        parsed.cancelAfterPercent(), donePct)
                                        .withStyle(ChatFormatting.RED), true);
                        return InteractionResultHolder.fail(stack);
                    }
                }
            }

            player.startUsingItem(hand);
            return InteractionResultHolder.consume(stack);
        }

        // --- No barrage: check cooldown ---
        boolean onCooldown = StrikeCooldownTracker.isOnCooldown(strikeUUID, tick);
        boolean blocked = switch (parsed.lockMode()) {
            case BARRAGE -> false;
            case COOLDOWN -> onCooldown;
            case BOTH -> onCooldown;
        };

        if (blocked) {
            sendBlockedCooldown(player, strikeUUID);
            return InteractionResultHolder.fail(stack);
        }

        // --- Instant activation ---
        if (parsed.chargeTicks() <= 0) {
            executeStrike(player, parsed, stack, level);
            player.getCooldowns().addCooldown(this, TRANSITION_COOLDOWN);
            return InteractionResultHolder.consume(stack);
        }

        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    @Nonnull
    public UseAnim getUseAnimation(@Nonnull ItemStack stack) {
        return UseAnim.BOW;
    }

    @Override
    public int getUseDuration(@Nonnull ItemStack stack) {
        return MAX_USE_DURATION;
    }

    /**
     * Called every tick while the player holds RMB.
     * Handles movement check, progress display, and completion.
     */
    @Override
    public void onUseTick(
            @Nonnull Level level,
            @Nonnull LivingEntity entity,
            @Nonnull ItemStack stack,
            int remainingTicks) {

        if (level.isClientSide()) return;
        if (!(entity instanceof Player player)) return;

        ParsedStrike parsed = StrikeNbtReader.read(stack);
        if (parsed == null) { player.stopUsingItem(); return; }

        int ticksUsed = MAX_USE_DURATION - remainingTicks;
        UUID strikeUUID = parsed.strikeUUID();
        boolean isCancelMode = StrikeTracker.isActive(strikeUUID) && parsed.cancelTicks() > 0;
        int requiredTicks = isCancelMode ? parsed.cancelTicks() : parsed.chargeTicks();

        if (requiredTicks <= 0) return;

        // --- Movement check ---
        if (!parsed.allowMovement() && ticksUsed > 1) {
            ChargeTracker.ChargeState state = ChargeTracker.getState(player.getUUID());
            if (state == null) {
                ChargeTracker.start(player.getUUID(), player.position());
            } else if (state.startPos().distanceToSqr(player.position()) > 0.25) {
                player.stopUsingItem();
                ChargeTracker.cancel(player.getUUID());
                player.displayClientMessage(
                        Component.translatable("sbwtweaks.strike.charge.moved")
                                .withStyle(ChatFormatting.RED), true);
                return;
            }
        }

        // --- Progress feedback ---
        int percent = Math.min(100, (ticksUsed * 100) / requiredTicks);
        int secLeft = Math.max(0, (requiredTicks - ticksUsed + 19) / 20);

        player.displayClientMessage(
                Component.translatable(
                        isCancelMode ? "sbwtweaks.strike.cancel_charging" : "sbwtweaks.strike.charge.charging",
                        percent, secLeft)
                        .withStyle(isCancelMode ? ChatFormatting.YELLOW : ChatFormatting.AQUA),
                true);

        // --- Charge complete ---
        if (ticksUsed >= requiredTicks) {
            if (isCancelMode) {
                ArtilleryStrikeHandler.cancelStrikeByUUID(strikeUUID);
                player.displayClientMessage(
                        Component.translatable("sbwtweaks.strike.cancelled")
                                .withStyle(ChatFormatting.GREEN), true);
                level.playSound(null, player.blockPosition(),
                        SoundEvents.NOTE_BLOCK_BASS.get(), SoundSource.PLAYERS, 1.5f, 0.5f);
            } else {
                executeStrike(player, parsed, stack, level);
            }

            player.stopUsingItem();
            ChargeTracker.cancel(player.getUUID());
            player.getCooldowns().addCooldown(this, TRANSITION_COOLDOWN);
        }
    }

    /**
     * Called when the player releases RMB before charge completes.
     */
    @Override
    public void releaseUsing(
            @Nonnull ItemStack stack,
            @Nonnull Level level,
            @Nonnull LivingEntity entity,
            int remainingTicks) {

        if (level.isClientSide()) return;
        if (!(entity instanceof Player player)) return;

        ChargeTracker.cancel(player.getUUID());
        player.displayClientMessage(
                Component.translatable("sbwtweaks.strike.charge.released")
                        .withStyle(ChatFormatting.GRAY), true);
    }

    // -------------------------------------------------------------------------
    // Strike execution
    // -------------------------------------------------------------------------

    /**
     * Validates final conditions, consumes a use, and fires the strike.
     */
    private static void executeStrike(
            Player player, ParsedStrike parsed, ItemStack stack, Level level) {

        MinecraftServer server = level.getServer();
        if (server == null) return;

        if (!StrikeRegistry.tryAcquire(server, player.getName().getString())) {
            player.displayClientMessage(
                    Component.translatable("sbwtweaks.strike.limit_reached")
                            .withStyle(ChatFormatting.RED), true);
            return;
        }

        Vec3 target = resolveTarget(player, level);
        if (target == null) {
            StrikeRegistry.release();
            player.displayClientMessage(
                    Component.translatable("sbwtweaks.strike.no_target", (int) MAX_AIM_DISTANCE)
                            .withStyle(ChatFormatting.RED), true);
            return;
        }

        // Consume one use
        int remaining = StrikeNbtReader.consumeUse(stack);

        UUID strikeUUID = parsed.strikeUUID();

        if (level instanceof ServerLevel serverLevel) {
            ArtilleryStrikeHandler.scheduleFixedIntervalStrike(
                    serverLevel, target, player,
                    parsed.config(), parsed.interval(), strikeUUID);
        }

        if (parsed.cooldown() > 0) {
            StrikeCooldownTracker.setCooldown(
                    strikeUUID, ArtilleryStrikeHandler.getServerTick(), parsed.cooldown());
        }

        // Fire feedback with uses info
        StrikeConfig cfg = parsed.config();
        Component usesInfo = (remaining >= 0)
                ? Component.translatable("sbwtweaks.strike.fired_uses",
                        cfg.shellCount(), (int) player.position().distanceTo(target), remaining)
                        .withStyle(ChatFormatting.DARK_RED, ChatFormatting.BOLD)
                : Component.translatable("sbwtweaks.strike.fired",
                        cfg.shellCount(), parsed.interval() / 20.0,
                        (int) cfg.spread(), (int) player.position().distanceTo(target))
                        .withStyle(ChatFormatting.DARK_RED, ChatFormatting.BOLD);

        player.displayClientMessage(usesInfo, true);

        level.playSound(null, player.blockPosition(),
                SoundEvents.BELL_BLOCK, SoundSource.PLAYERS, 2.0f, 0.5f);

        SbwTweaks.LOGGER.info(
                "[SBW Tweaks] Player '{}' fired strike UUID={} at ({},{},{}) shells={} usesLeft={}",
                player.getName().getString(), strikeUUID,
                (int) target.x, (int) target.y, (int) target.z,
                cfg.shellCount(), remaining);
    }

    // -------------------------------------------------------------------------
    // Blocked feedback (action bar — one-time, not spamming)
    // -------------------------------------------------------------------------

    private static void sendBlockedBarrage(Player player, UUID strikeUUID) {
        long tick = ArtilleryStrikeHandler.getServerTick();
        Optional<BarrageStatus> st = StrikeTracker.getStatus(strikeUUID, tick);
        if (st.isPresent()) {
            BarrageStatus s = st.get();
            player.displayClientMessage(
                    Component.translatable("sbwtweaks.strike.blocked.barrage",
                            s.shellsRemaining(), s.totalShells(),
                            s.estimatedSecondsRemaining() / 60,
                            s.estimatedSecondsRemaining() % 60)
                            .withStyle(ChatFormatting.RED), true);
        }
    }

    private static void sendBlockedCooldown(Player player, UUID strikeUUID) {
        long tick = ArtilleryStrikeHandler.getServerTick();
        int sec = StrikeCooldownTracker.getRemainingSeconds(strikeUUID, tick);
        player.displayClientMessage(
                Component.translatable("sbwtweaks.strike.blocked.cooldown_time",
                        sec / 60, sec % 60)
                        .withStyle(ChatFormatting.GRAY), true);
    }

    // -------------------------------------------------------------------------
    // Utility
    // -------------------------------------------------------------------------

    @Nullable
    private static Vec3 resolveTarget(Player player, Level level) {
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getLookAngle().scale(MAX_AIM_DISTANCE));
        BlockHitResult hit = level.clip(new ClipContext(
                eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        return (hit.getType() == HitResult.Type.MISS) ? null : hit.getLocation();
    }
}