package com.paralax.sbwtweaks.artillery;

import com.paralax.sbwtweaks.SbwTweaks;
import com.paralax.sbwtweaks.artillery.StrikeNbtReader.LockMode;
import com.paralax.sbwtweaks.artillery.StrikeNbtReader.ParsedStrike;
import com.paralax.sbwtweaks.artillery.StrikeTracker.BarrageStatus;
import com.paralax.sbwtweaks.artillery.pattern.ShellMixEntry;
import com.paralax.sbwtweaks.artillery.pattern.ShellType;
import com.paralax.sbwtweaks.artillery.pattern.StrikeConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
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
import org.joml.Vector3f;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Non-stackable hold-to-activate artillery strike controller with
 * laser targeting beam, limited uses, and detailed tooltip.
 *
 * <h2>Interaction flow</h2>
 * <ol>
 *   <li>Player holds RMB → red laser beam appears from eyes to target block.</li>
 *   <li>Beam is visible to ALL nearby players via server-sent particles.</li>
 *   <li>After {@code charge_ticks} → strike fires at the beam's target.</li>
 *   <li>Release RMB early → beam disappears, charge cancelled.</li>
 *   <li>If {@code allow_look=0} and player rotates camera → charge cancelled.</li>
 *   <li>If {@code allow_movement=0} and player moves → charge cancelled.</li>
 *   <li>Hold RMB on active barrage → yellow beam, cancel charge mode.</li>
 * </ol>
 *
 * <h2>Laser beam</h2>
 * <p>Uses {@link DustParticleOptions} particles spaced every 2 blocks
 * along the ray from the player's eye position to the targeted block.
 * A bright {@code ELECTRIC_SPARK} marker is placed at the impact point.
 * The beam color indicates mode:
 * <ul>
 *   <li><b>Red</b> — targeting / charging a new strike</li>
 *   <li><b>Yellow</b> — cancel mode (cancelling active barrage)</li>
 * </ul>
 *
 * @author paralax
 * @since 1.0.0
 */
public class StrikeDesignatorItem extends Item {

    private static final double MAX_AIM_DISTANCE = 300.0;
    private static final int MAX_USE_DURATION = 72000;
    private static final int TRANSITION_COOLDOWN = 10;

    /**
     * Angular threshold in degrees for camera rotation cancellation.
     * If the player rotates more than this from their initial aim,
     * the charge is cancelled (when {@code allow_look=0}).
     */
    private static final float LOOK_THRESHOLD_DEG = 5.0f;

    /**
     * How often to render the laser beam (in ticks).
     * Every 2 ticks balances visual quality and network performance.
     */
    private static final int BEAM_RENDER_INTERVAL = 2;

    /**
     * Distance between particles along the beam (in blocks).
     */
    private static final double BEAM_PARTICLE_SPACING = 2.0;

    /**
     * Maximum number of particles per beam render to prevent lag.
     */
    private static final int BEAM_MAX_PARTICLES = 150;

    // --- Beam colors ---
    private static final DustParticleOptions BEAM_RED = new DustParticleOptions(
            new Vector3f(1.0f, 0.15f, 0.15f), 0.8f);
    private static final DustParticleOptions BEAM_YELLOW = new DustParticleOptions(
            new Vector3f(1.0f, 0.8f, 0.2f), 0.8f);

    public StrikeDesignatorItem() {
        super(new Item.Properties().stacksTo(1));
    }

    // -------------------------------------------------------------------------
    // Durability bar
    // -------------------------------------------------------------------------

    @Override
    public boolean isBarVisible(@Nonnull ItemStack stack) {
        ParsedStrike p = StrikeNbtReader.read(stack);
        return p != null && p.maxUses() > 0;
    }

    @Override
    public int getBarWidth(@Nonnull ItemStack stack) {
        ParsedStrike p = StrikeNbtReader.read(stack);
        if (p == null || p.maxUses() <= 0) return 13;
        return Math.round(13.0f * p.usesLeft() / p.maxUses());
    }

    @Override
    public int getBarColor(@Nonnull ItemStack stack) {
        ParsedStrike p = StrikeNbtReader.read(stack);
        if (p == null || p.maxUses() <= 0) return 0x00FF00;
        float ratio = (float) p.usesLeft() / p.maxUses();
        if (ratio > 0.5f) return 0x00FF00;
        if (ratio > 0.25f) return 0xFFFF00;
        return 0xFF0000;
    }

    // -------------------------------------------------------------------------
    // Tooltip
    // -------------------------------------------------------------------------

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

        // --- Ballistic trajectory ---
        tooltip.add(Component.literal(""));
        tooltip.add(Component.translatable("sbwtweaks.tooltip.azimuth", cfg.azimuthDisplay())
                .withStyle(ChatFormatting.DARK_GREEN));
        tooltip.add(Component.translatable("sbwtweaks.tooltip.flight_dist", cfg.flightDistDisplay())
                .withStyle(ChatFormatting.DARK_GREEN));
        tooltip.add(Component.translatable("sbwtweaks.tooltip.flight_speed",
                        String.format("%.1f", cfg.flightSpeed()))
                .withStyle(ChatFormatting.DARK_GREEN));

        // --- Burst info ---
        if (cfg.burstSize() > 1) {
            tooltip.add(Component.translatable("sbwtweaks.tooltip.burst", cfg.burstSize())
                    .withStyle(ChatFormatting.AQUA));
            if (cfg.burstJitterMax() > 0) {
                tooltip.add(Component.translatable("sbwtweaks.tooltip.burst_jitter",
                        cfg.burstJitterMin(), cfg.burstJitterMax())
                        .withStyle(ChatFormatting.DARK_AQUA));
            }
        }

        // --- Shell type info ---
        if (cfg.isMixed()) {
            tooltip.add(Component.translatable("sbwtweaks.tooltip.shell_mix")
                    .withStyle(ChatFormatting.GOLD));
            for (ShellMixEntry e : cfg.shellTypes()) {
                int pct = (e.weight() * 100) / cfg.totalWeight();
                String colorSuffix = (e.type() == ShellType.SMOKE && e.hasSmokeColor())
                        ? " #" + Integer.toHexString(e.effectiveSmokeColor())
                        : "";
                tooltip.add(Component.literal(
                        "  " + e.type().displayName + " " + pct + "%" + colorSuffix)
                        .withStyle(ChatFormatting.GRAY));
            }
        } else {
            ShellMixEntry primary = cfg.primaryShellType();
            if (primary.type() != ShellType.HE) {
                String colorSuffix = (primary.type() == ShellType.SMOKE && primary.hasSmokeColor())
                        ? " #" + Integer.toHexString(primary.effectiveSmokeColor())
                        : "";
                tooltip.add(Component.translatable("sbwtweaks.tooltip.shell_type",
                        primary.type().displayName + colorSuffix)
                        .withStyle(ChatFormatting.GOLD));
            }
        }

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

        // --- Restrictions ---
        if (!p.allowMovement()) {
            tooltip.add(Component.translatable("sbwtweaks.tooltip.no_movement")
                    .withStyle(ChatFormatting.DARK_RED));
        }
        if (!p.allowLook()) {
            tooltip.add(Component.translatable("sbwtweaks.tooltip.no_look")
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

        // --- UUID ---
        tooltip.add(Component.literal(""));
        tooltip.add(Component.translatable("sbwtweaks.tooltip.uuid",
                        StrikeNbtReader.shortUUID(strikeUUID))
                .withStyle(ChatFormatting.DARK_GRAY));
    }

    // -------------------------------------------------------------------------
    // Hold-to-use mechanics
    // -------------------------------------------------------------------------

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

        // --- Check exhausted ---
        if (parsed.isExhausted()) {
            player.displayClientMessage(
                    Component.translatable("sbwtweaks.strike.exhausted")
                            .withStyle(ChatFormatting.DARK_RED), true);
            return InteractionResultHolder.fail(stack);
        }

        // --- Active barrage: enter cancel mode or block ---
        if (barrageActive) {
            boolean barrageBlocks = switch (parsed.lockMode()) {
                case BARRAGE, BOTH -> true;
                case COOLDOWN -> false;
            };

            if (barrageBlocks) {
                if (parsed.cancelTicks() <= 0) {
                    sendBlockedBarrage(player, strikeUUID);
                    return InteractionResultHolder.fail(stack);
                }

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
        }

        // --- Cooldown ALWAYS blocks (BUG FIX) ---
        boolean onCooldown = StrikeCooldownTracker.isOnCooldown(strikeUUID, tick);
        if (onCooldown) {
            sendBlockedCooldown(player, strikeUUID);
            return InteractionResultHolder.fail(stack);
        }

        // --- Instant fire (no charge) ---
        if (parsed.chargeTicks() <= 0) {
            executeStrike(player, parsed, stack, level);
            player.getCooldowns().addCooldown(this, TRANSITION_COOLDOWN);
            return InteractionResultHolder.consume(stack);
        }

        // --- Begin charge ---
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
     *
     * <p>Handles:
     * <ul>
     *   <li>Movement check (if {@code allow_movement=0})</li>
     *   <li>Camera rotation check (if {@code allow_look=0})</li>
     *   <li>Laser beam particle rendering</li>
     *   <li>Charge progress display</li>
     *   <li>Charge completion → fire or cancel</li>
     * </ul>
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

        // --- Initialize tracking on first tick ---
        if (ticksUsed <= 1) {
            ChargeTracker.start(player.getUUID(), player.position(),
                    player.getYRot(), player.getXRot());
        }

        ChargeTracker.ChargeState state = ChargeTracker.getState(player.getUUID());
        if (state == null) {
            // Should not happen, but guard against it
            ChargeTracker.start(player.getUUID(), player.position(),
                    player.getYRot(), player.getXRot());
            state = ChargeTracker.getState(player.getUUID());
        }

        // --- Movement check ---
        if (!parsed.allowMovement() && ticksUsed > 1) {
            if (state.startPos().distanceToSqr(player.position()) > 0.25) {
                player.stopUsingItem();
                ChargeTracker.cancel(player.getUUID());
                player.displayClientMessage(
                        Component.translatable("sbwtweaks.strike.charge.moved")
                                .withStyle(ChatFormatting.RED), true);
                return;
            }
        }

        // --- Camera rotation check ---
        if (!parsed.allowLook() && ticksUsed > 1) {
            if (ChargeTracker.hasLookChanged(state,
                    player.getYRot(), player.getXRot(), LOOK_THRESHOLD_DEG)) {
                player.stopUsingItem();
                ChargeTracker.cancel(player.getUUID());
                player.displayClientMessage(
                        Component.translatable("sbwtweaks.strike.charge.looked")
                                .withStyle(ChatFormatting.RED), true);
                return;
            }
        }

        // --- Laser beam rendering ---
        if (level instanceof ServerLevel serverLevel && ticksUsed % BEAM_RENDER_INTERVAL == 0) {
            Vec3 beamTarget = resolveTarget(player, level);
            if (beamTarget != null) {
                renderLaserBeam(serverLevel, player, beamTarget, isCancelMode);
            }
        }

        // --- Progress feedback ---
        int percent = Math.min(100, (ticksUsed * 100) / requiredTicks);
        int secLeft = Math.max(0, (requiredTicks - ticksUsed + 19) / 20);

        player.displayClientMessage(
                Component.translatable(
                        isCancelMode
                                ? "sbwtweaks.strike.cancel_charging"
                                : "sbwtweaks.strike.charge.charging",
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
    // Laser beam rendering
    // -------------------------------------------------------------------------

    /**
     * Sends particles along a line from the player's eyes to the target,
     * visible to ALL nearby players via {@link ServerLevel#sendParticles}.
     *
     * <p>Particle spacing is {@link #BEAM_PARTICLE_SPACING} blocks. The beam
     * is capped at {@link #BEAM_MAX_PARTICLES} to prevent network lag.
     *
     * <p>A bright impact marker ({@code ELECTRIC_SPARK}) is placed at the
     * target point for visibility.
     *
     * @param level        the server level
     * @param player       the player aiming the designator
     * @param target       the target block position
     * @param isCancelMode {@code true} to use yellow beam (cancel mode)
     */
    private static void renderLaserBeam(
            @Nonnull ServerLevel level,
            @Nonnull Player player,
            @Nonnull Vec3 target,
            boolean isCancelMode) {

        Vec3 start = player.getEyePosition();
        Vec3 toTarget = target.subtract(start);
        double distance = toTarget.length();

        if (distance < 1.0) return;

        Vec3 step = toTarget.normalize().scale(BEAM_PARTICLE_SPACING);
        int stepCount = (int) (distance / BEAM_PARTICLE_SPACING);
        stepCount = Math.min(stepCount, BEAM_MAX_PARTICLES);

        DustParticleOptions dust = isCancelMode ? BEAM_YELLOW : BEAM_RED;

        // --- Beam particles along the ray ---
        Vec3 pos = start;
        for (int i = 0; i < stepCount; i++) {
            pos = pos.add(step);
            level.sendParticles(dust, pos.x, pos.y, pos.z,
                    1, 0, 0, 0, 0);
        }

        // --- Impact marker: bright sparks at the target ---
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                target.x, target.y + 0.1, target.z,
                5, 0.15, 0.15, 0.15, 0.02);
    }

    // -------------------------------------------------------------------------
    // Strike execution
    // -------------------------------------------------------------------------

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
                "[SBW Tweaks] Player '{}' fired strike UUID={} at ({},{},{}) "
                + "shells={} az={} dist={} usesLeft={}",
                player.getName().getString(), strikeUUID,
                (int) target.x, (int) target.y, (int) target.z,
                cfg.shellCount(), cfg.azimuthDisplay(),
                cfg.flightDistDisplay(), remaining);
    }

    // -------------------------------------------------------------------------
    // Blocked feedback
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
