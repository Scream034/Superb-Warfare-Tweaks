package com.paralax.sbwtweaks.artillery.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.paralax.sbwtweaks.SbwTweaks;
import com.paralax.sbwtweaks.artillery.ArtilleryStrikeHandler;
import com.paralax.sbwtweaks.artillery.SbwGameRules;
import com.paralax.sbwtweaks.artillery.StrikeCooldownTracker;
import com.paralax.sbwtweaks.artillery.StrikeNbtReader;
import com.paralax.sbwtweaks.artillery.StrikeNbtReader.ParsedStrike;
import com.paralax.sbwtweaks.artillery.StrikeRegistry;
import com.paralax.sbwtweaks.artillery.StrikeTracker;
import com.paralax.sbwtweaks.artillery.StrikeTracker.BarrageStatus;
import com.paralax.sbwtweaks.artillery.pattern.ShellMixEntry;
import com.paralax.sbwtweaks.artillery.pattern.ShellType;
import com.paralax.sbwtweaks.artillery.pattern.SpreadPattern;
import com.paralax.sbwtweaks.artillery.pattern.StrikeConfig;
import com.paralax.sbwtweaks.init.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Registers and handles the {@code /sbwtweaks strike} command tree.
 *
 * <h2>Subcommands</h2>
 *
 * <h3>Gameplay</h3>
 * <ul>
 *   <li>{@code raw <pos> <shells> <spread> <interval> [pattern] [burst] [azMin] [azMax] [dist]}
 *       — fire a barrage at explicit coordinates with optional ballistic params</li>
 *   <li>{@code cancel all} — cancel all active barrages</li>
 *   <li>{@code cancel <uuid>} — cancel a specific barrage</li>
 *   <li>{@code reload <player> [amount] [uuid]} — refill designator uses</li>
 *   <li>{@code status} — show active/limit count</li>
 * </ul>
 *
 * <h3>Debug (requires held designator)</h3>
 * <ul>
 *   <li>{@code debug fire} — force-fire the held designator at aim target</li>
 *   <li>{@code debug cancel} — force-cancel the held designator's barrage</li>
 *   <li>{@code debug finish} — instantly complete the held barrage</li>
 *   <li>{@code debug refill} — restore uses to max</li>
 *   <li>{@code debug info} — dump full item state to chat</li>
 * </ul>
 *
 * @author paralax
 * @since 1.0.0
 */
@Mod.EventBusSubscriber(modid = SbwTweaks.MOD_ID)
public final class StrikeCommand {

    private StrikeCommand() {}

    private static final int PERM = 2;

    /** Bit flags for optional argument presence in raw command. */
    private static final int HAS_NONE     = 0;
    private static final int HAS_PATTERN  = 1;
    private static final int HAS_BURST    = 2;
    private static final int HAS_AZIMUTH  = 4;
    private static final int HAS_DIST     = 8;

    /**
     * Registers the full command tree on server start.
     *
     * @param event the command registration event
     */
    @SubscribeEvent
    public static void onRegister(RegisterCommandsEvent event) {
        register(event.getDispatcher());
        SbwTweaks.LOGGER.info("[SBW Tweaks] /sbwtweaks strike command registered.");
    }

    private static void register(@Nonnull CommandDispatcher<CommandSourceStack> d) {
        d.register(
            Commands.literal("sbwt").requires(s -> s.hasPermission(PERM))
                .then(Commands.literal("strike")

                    // --- raw ---
                    .then(Commands.literal("raw")
                        .then(Commands.argument("pos", Vec3Argument.vec3())
                            .then(Commands.argument("shells", IntegerArgumentType.integer(1, 200))
                                .then(Commands.argument("spread", DoubleArgumentType.doubleArg(
                                        0.5, StrikeNbtReader.MAX_SPREAD))
                                    .then(Commands.argument("interval", IntegerArgumentType.integer(1, 1200))

                                        // interval only
                                        .executes(ctx -> rawStrike(ctx, HAS_NONE))

                                        .then(Commands.argument("pattern", StringArgumentType.word())

                                            // interval + pattern
                                            .executes(ctx -> rawStrike(ctx, HAS_PATTERN))

                                            .then(Commands.argument("burst", IntegerArgumentType.integer(
                                                    1, StrikeNbtReader.MAX_BURST_SIZE))

                                                // interval + pattern + burst
                                                .executes(ctx -> rawStrike(ctx, HAS_PATTERN | HAS_BURST))

                                                .then(Commands.argument("azMin", DoubleArgumentType.doubleArg(0, 360))
                                                    .then(Commands.argument("azMax", DoubleArgumentType.doubleArg(0, 360))

                                                        // + azimuth
                                                        .executes(ctx -> rawStrike(ctx,
                                                                HAS_PATTERN | HAS_BURST | HAS_AZIMUTH))

                                                        .then(Commands.argument("dist", DoubleArgumentType.doubleArg(
                                                                10, StrikeNbtReader.MAX_FLIGHT_DIST))

                                                            // + azimuth + dist
                                                            .executes(ctx -> rawStrike(ctx,
                                                                    HAS_PATTERN | HAS_BURST | HAS_AZIMUTH | HAS_DIST))
                                                        )
                                                    )
                                                )
                                            )
                                        )
                                    )
                                )
                            )
                        )
                    )

                    // --- cancel ---
                    .then(Commands.literal("cancel")
                        .then(Commands.literal("all")
                            .executes(StrikeCommand::cancelAll))
                        .then(Commands.argument("uuid", StringArgumentType.word())
                            .executes(StrikeCommand::cancelUUID)))

                    // --- reload ---
                    .then(Commands.literal("reload")
                        .then(Commands.argument("player", EntityArgument.player())
                            .then(Commands.argument("amount", IntegerArgumentType.integer(1, 100))
                                .then(Commands.argument("uuid", StringArgumentType.word())
                                    .executes(ctx -> reload(ctx, true)))
                                .executes(ctx -> reload(ctx, false)))
                            .executes(StrikeCommand::reloadDefault)))

                    // --- status ---
                    .then(Commands.literal("status")
                        .executes(StrikeCommand::status))

                    // --- debug ---
                    .then(Commands.literal("debug")
                        .then(Commands.literal("fire")
                            .executes(StrikeCommand::debugFire))
                        .then(Commands.literal("cancel")
                            .executes(StrikeCommand::debugCancel))
                        .then(Commands.literal("finish")
                            .executes(StrikeCommand::debugFinish))
                        .then(Commands.literal("refill")
                            .executes(StrikeCommand::debugRefill))
                        .then(Commands.literal("info")
                            .executes(StrikeCommand::debugInfo)))
                )
        );
    }

    // =====================================================================
    // RAW
    // =====================================================================

    private static int rawStrike(CommandContext<CommandSourceStack> ctx, int flags)
            throws CommandSyntaxException {

        CommandSourceStack src = ctx.getSource();
        MinecraftServer server = src.getServer();
        Vec3 pos = Vec3Argument.getVec3(ctx, "pos");
        int shells = IntegerArgumentType.getInteger(ctx, "shells");
        double spread = DoubleArgumentType.getDouble(ctx, "spread");
        int interval = IntegerArgumentType.getInteger(ctx, "interval");

        // --- Pattern ---
        SpreadPattern pat = SpreadPattern.GAUSSIAN;
        if ((flags & HAS_PATTERN) != 0) {
            try {
                pat = SpreadPattern.valueOf(
                        StringArgumentType.getString(ctx, "pattern").toUpperCase());
            } catch (IllegalArgumentException e) {
                src.sendFailure(Component.literal(
                        "Unknown pattern. Valid: GAUSSIAN, RANDOM, CHESS, SECTOR, RING."));
                return 0;
            }
        }

        // --- Burst ---
        int burst = ((flags & HAS_BURST) != 0)
                ? IntegerArgumentType.getInteger(ctx, "burst") : 1;

        // --- Azimuth ---
        double azMin = ((flags & HAS_AZIMUTH) != 0)
                ? DoubleArgumentType.getDouble(ctx, "azMin") : 0.0;
        double azMax = ((flags & HAS_AZIMUTH) != 0)
                ? DoubleArgumentType.getDouble(ctx, "azMax") : 360.0;

        // --- Flight distance ---
        double dist = ((flags & HAS_DIST) != 0)
                ? DoubleArgumentType.getDouble(ctx, "dist") : 300.0;

        if (!StrikeRegistry.tryAcquire(server, src.getTextName())) {
            src.sendFailure(Component.literal(
                    "Limit reached (sbwMaxConcurrentStrikes="
                    + SbwGameRules.getLimit(server) + ")."));
            return 0;
        }

        ServerLevel level = src.getLevel();

        // Default HE shell type for command-triggered strikes
        ShellMixEntry defaultHE = new ShellMixEntry(
                ShellType.HE, 1,
                55f, 75f, 80f, 100f, 5.5f, 7f, -1);

        StrikeConfig cfg = new StrikeConfig(
                shells, 0, spread, pat,
                1, 1, 60, 85,
                burst, 0, 0,
                List.of(defaultHE),
                azMin, azMax,
                dist, dist, 3.0);

        UUID strikeUUID = UUID.randomUUID();
        ArtilleryStrikeHandler.scheduleFixedIntervalStrike(
                level, pos, null, cfg, interval, strikeUUID);

        String azInfo = ((flags & HAS_AZIMUTH) != 0)
                ? " az=" + (int) azMin + "°–" + (int) azMax + "°"
                : " az=ALL";
        String distInfo = " dist=" + (int) dist + "b";

        src.sendSuccess(() -> Component.literal(
                "[SBW] Strike: " + shells + " shells"
                + (burst > 1 ? " (burst=" + burst + ")" : "")
                + " at " + (int) pos.x + "," + (int) pos.y + "," + (int) pos.z
                + azInfo + distInfo)
                .withStyle(ChatFormatting.GREEN), true);
        return 1;
    }

    // =====================================================================
    // CANCEL
    // =====================================================================

    private static int cancelAll(CommandContext<CommandSourceStack> ctx) {
        ArtilleryStrikeHandler.cancelAll();
        ctx.getSource().sendSuccess(() -> Component.literal(
                "[SBW] All strikes cancelled.").withStyle(ChatFormatting.GREEN), true);
        return 1;
    }

    private static int cancelUUID(CommandContext<CommandSourceStack> ctx) {
        String s = StringArgumentType.getString(ctx, "uuid");
        try {
            UUID uuid = UUID.fromString(s);
            ArtilleryStrikeHandler.cancelStrikeByUUID(uuid);
            ctx.getSource().sendSuccess(() -> Component.literal(
                    "[SBW] Strike " + s + " cancelled.").withStyle(ChatFormatting.GREEN), true);
            return 1;
        } catch (IllegalArgumentException e) {
            ctx.getSource().sendFailure(Component.literal("Invalid UUID: " + s));
            return 0;
        }
    }

    // =====================================================================
    // RELOAD
    // =====================================================================

    private static int reloadDefault(CommandContext<CommandSourceStack> ctx)
            throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(ctx, "player");
        return doReload(ctx.getSource(), player, 1, null);
    }

    private static int reload(CommandContext<CommandSourceStack> ctx, boolean hasUuid)
            throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(ctx, "player");
        int amount = IntegerArgumentType.getInteger(ctx, "amount");
        String uuidFilter = hasUuid ? StringArgumentType.getString(ctx, "uuid") : null;
        return doReload(ctx.getSource(), player, amount, uuidFilter);
    }

    /**
     * Scans the player's inventory for strike designators and adds uses.
     *
     * @param src        command source for feedback messages
     * @param player     target player
     * @param amount     uses to add per matching item
     * @param uuidFilter if non-null, only items whose short UUID starts with this
     * @return number of items reloaded
     */
    private static int doReload(
            CommandSourceStack src, ServerPlayer player,
            int amount, @Nullable String uuidFilter) {

        Inventory inv = player.getInventory();
        int reloaded = 0;

        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.isEmpty()) continue;
            if (!stack.is(ModItems.STRIKE_DESIGNATOR.get())) continue;
            if (!StrikeNbtReader.isStrikeDevice(stack)) continue;

            if (uuidFilter != null) {
                ParsedStrike parsed = StrikeNbtReader.read(stack);
                if (parsed == null) continue;
                String shortId = StrikeNbtReader.shortUUID(parsed.strikeUUID());
                if (!shortId.startsWith(uuidFilter.toLowerCase())) continue;
            }

            int result = StrikeNbtReader.addUses(stack, amount);
            if (result >= 0) reloaded++;
        }

        if (reloaded > 0) {
            final int r = reloaded;
            src.sendSuccess(() -> Component.literal(
                    "[SBW] Reloaded " + r + " designator(s) for "
                    + player.getName().getString() + " (+" + amount + ")")
                    .withStyle(ChatFormatting.GREEN), true);
            player.displayClientMessage(
                    Component.translatable("sbwtweaks.reload.received", amount)
                            .withStyle(ChatFormatting.GREEN), true);
        } else {
            src.sendFailure(Component.literal(
                    "No matching designators in " + player.getName().getString()
                    + "'s inventory."));
        }

        return reloaded;
    }

    // =====================================================================
    // STATUS
    // =====================================================================

    private static int status(CommandContext<CommandSourceStack> ctx) {
        int active = StrikeRegistry.getActive();
        int limit = SbwGameRules.getLimit(ctx.getSource().getServer());
        ctx.getSource().sendSuccess(() -> Component.literal(
                "[SBW] Active: " + active + "/" + limit
                + (limit == 0 ? " (DISABLED)" : ""))
                .withStyle(active >= limit && limit > 0
                        ? ChatFormatting.RED : ChatFormatting.GREEN), false);
        return active;
    }

    // =====================================================================
    // DEBUG
    // =====================================================================

    /**
     * Reads the held designator and returns its parsed data,
     * or sends an error message and returns null.
     */
    @Nullable
    private static ParsedStrike getHeldStrike(CommandContext<CommandSourceStack> ctx)
            throws CommandSyntaxException {

        ServerPlayer player = ctx.getSource().getPlayerOrException();
        ItemStack stack = player.getMainHandItem();

        if (!stack.is(ModItems.STRIKE_DESIGNATOR.get())) {
            ctx.getSource().sendFailure(Component.literal(
                    "[SBW Debug] Not holding a strike designator.")
                    .withStyle(ChatFormatting.RED));
            return null;
        }

        ParsedStrike parsed = StrikeNbtReader.read(stack);
        if (parsed == null) {
            ctx.getSource().sendFailure(Component.literal(
                    "[SBW Debug] Held item has invalid or missing SbwStrike NBT.")
                    .withStyle(ChatFormatting.RED));
            return null;
        }

        return parsed;
    }

    /**
     * Force-fires the held designator at the player's aim target,
     * bypassing charge time, cooldown, and uses.
     */
    private static int debugFire(CommandContext<CommandSourceStack> ctx)
            throws CommandSyntaxException {

        ServerPlayer player = ctx.getSource().getPlayerOrException();
        ParsedStrike parsed = getHeldStrike(ctx);
        if (parsed == null) return 0;

        MinecraftServer server = ctx.getSource().getServer();
        if (!StrikeRegistry.tryAcquire(server, "DEBUG:" + player.getName().getString())) {
            ctx.getSource().sendFailure(Component.literal(
                    "[SBW Debug] Global strike limit reached."));
            return 0;
        }

        Vec3 target = resolveTarget(player);
        if (target == null) {
            StrikeRegistry.release();
            ctx.getSource().sendFailure(Component.literal(
                    "[SBW Debug] No target in range."));
            return 0;
        }

        ArtilleryStrikeHandler.scheduleFixedIntervalStrike(
                (ServerLevel) player.level(), target, player,
                parsed.config(), parsed.interval(), parsed.strikeUUID());

        ctx.getSource().sendSuccess(() -> Component.literal(
                "[SBW Debug] Force-fired at "
                + (int) target.x + "," + (int) target.y + "," + (int) target.z
                + " | UUID=" + StrikeNbtReader.shortUUID(parsed.strikeUUID())
                + " | az=" + parsed.config().azimuthDisplay()
                + " | dist=" + parsed.config().flightDistDisplay())
                .withStyle(ChatFormatting.LIGHT_PURPLE), true);

        SbwTweaks.LOGGER.info("[SBW Debug] Force-fire by '{}' UUID={}",
                player.getName().getString(), parsed.strikeUUID());
        return 1;
    }

    /**
     * Force-cancels the held designator's active barrage.
     */
    private static int debugCancel(CommandContext<CommandSourceStack> ctx)
            throws CommandSyntaxException {

        ParsedStrike parsed = getHeldStrike(ctx);
        if (parsed == null) return 0;

        UUID uuid = parsed.strikeUUID();
        if (!StrikeTracker.isActive(uuid)) {
            ctx.getSource().sendFailure(Component.literal(
                    "[SBW Debug] No active barrage for this item.")
                    .withStyle(ChatFormatting.YELLOW));
            return 0;
        }

        ArtilleryStrikeHandler.cancelStrikeByUUID(uuid);
        ctx.getSource().sendSuccess(() -> Component.literal(
                "[SBW Debug] Barrage cancelled: " + StrikeNbtReader.shortUUID(uuid))
                .withStyle(ChatFormatting.LIGHT_PURPLE), true);
        return 1;
    }

    /**
     * Instantly completes the held designator's barrage.
     */
    private static int debugFinish(CommandContext<CommandSourceStack> ctx)
            throws CommandSyntaxException {

        ParsedStrike parsed = getHeldStrike(ctx);
        if (parsed == null) return 0;

        UUID uuid = parsed.strikeUUID();
        if (!StrikeTracker.isActive(uuid)) {
            ctx.getSource().sendFailure(Component.literal(
                    "[SBW Debug] No active barrage for this item.")
                    .withStyle(ChatFormatting.YELLOW));
            return 0;
        }

        ArtilleryStrikeHandler.cancelStrikeByUUID(uuid);
        ctx.getSource().sendSuccess(() -> Component.literal(
                "[SBW Debug] Barrage force-finished: " + StrikeNbtReader.shortUUID(uuid))
                .withStyle(ChatFormatting.LIGHT_PURPLE), true);
        return 1;
    }

    /**
     * Restores the held designator's uses to max_uses.
     */
    private static int debugRefill(CommandContext<CommandSourceStack> ctx)
            throws CommandSyntaxException {

        ServerPlayer player = ctx.getSource().getPlayerOrException();
        ItemStack stack = player.getMainHandItem();

        ParsedStrike parsed = getHeldStrike(ctx);
        if (parsed == null) return 0;

        if (parsed.maxUses() <= 0) {
            ctx.getSource().sendSuccess(() -> Component.literal(
                    "[SBW Debug] Item has unlimited uses, nothing to refill.")
                    .withStyle(ChatFormatting.YELLOW), false);
            return 0;
        }

        int toAdd = parsed.maxUses() - parsed.usesLeft();
        if (toAdd <= 0) {
            ctx.getSource().sendSuccess(() -> Component.literal(
                    "[SBW Debug] Already at max uses (" + parsed.maxUses() + ").")
                    .withStyle(ChatFormatting.YELLOW), false);
            return 0;
        }

        int result = StrikeNbtReader.addUses(stack, toAdd);
        ctx.getSource().sendSuccess(() -> Component.literal(
                "[SBW Debug] Refilled to " + result + "/" + parsed.maxUses())
                .withStyle(ChatFormatting.LIGHT_PURPLE), true);
        return 1;
    }

    /**
     * Dumps all readable information about the held designator to chat,
     * including ballistic trajectory parameters.
     */
    private static int debugInfo(CommandContext<CommandSourceStack> ctx)
            throws CommandSyntaxException {

        ParsedStrike p = getHeldStrike(ctx);
        if (p == null) return 0;

        CommandSourceStack src = ctx.getSource();
        UUID uuid = p.strikeUUID();
        long tick = ArtilleryStrikeHandler.getServerTick();
        StrikeConfig cfg = p.config();

        src.sendSuccess(() -> Component.literal("=== Strike Designator Debug ===")
                .withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD), false);

        src.sendSuccess(() -> Component.literal(
                "UUID: " + uuid).withStyle(ChatFormatting.GRAY), false);

        src.sendSuccess(() -> Component.literal(
                "Shells: " + cfg.shellCount()
                + " | Spread: " + (int) cfg.spread() + "b"
                + " | Interval: " + (p.interval() / 20.0) + "s"
                + " | Pattern: " + cfg.pattern().displayName)
                .withStyle(ChatFormatting.WHITE), false);

        // Ballistic info
        src.sendSuccess(() -> Component.literal(
                "Azimuth: " + cfg.azimuthDisplay()
                + " | Dist: " + cfg.flightDistDisplay()
                + " | Speed: " + String.format("%.1f", cfg.flightSpeed()) + " b/t"
                + " | Height: " + (int) cfg.spawnHeightMin() + "–" + (int) cfg.spawnHeightMax() + "b")
                .withStyle(ChatFormatting.DARK_GREEN), false);

        // Burst info
        if (cfg.burstSize() > 1) {
            src.sendSuccess(() -> Component.literal(
                    "Burst: " + cfg.burstSize() + "/wave"
                    + " | Jitter: " + cfg.burstJitterMin() + "-" + cfg.burstJitterMax() + "t")
                    .withStyle(ChatFormatting.AQUA), false);
        }

        // Shell types info
        if (cfg.isMixed()) {
            StringBuilder sb = new StringBuilder("Shell Mix: ");
            for (ShellMixEntry e : cfg.shellTypes()) {
                sb.append(e.type().displayName)
                  .append("(w=").append(e.weight()).append(") ");
            }
            String mixStr = sb.toString().trim();
            src.sendSuccess(() -> Component.literal(mixStr)
                    .withStyle(ChatFormatting.GOLD), false);
        } else {
            ShellMixEntry primary = cfg.primaryShellType();
            src.sendSuccess(() -> Component.literal(
                    "Shell Type: " + primary.type().displayName)
                    .withStyle(ChatFormatting.GOLD), false);
        }

        src.sendSuccess(() -> Component.literal(
                "Charge: " + (p.chargeTicks() / 20.0) + "s"
                + " | Cancel: " + (p.cancelTicks() / 20.0) + "s"
                + " | Cancel after: " + p.cancelAfterPercent() + "%"
                + " | Move: " + (p.allowMovement() ? "yes" : "no"))
                .withStyle(ChatFormatting.WHITE), false);

        src.sendSuccess(() -> Component.literal(
                "Lock: " + p.lockMode().name()
                + " | Cooldown: " + (p.cooldown() / 20.0) + "s")
                .withStyle(ChatFormatting.WHITE), false);

        // Damage info per type
        for (ShellMixEntry e : cfg.shellTypes()) {
            src.sendSuccess(() -> Component.literal(
                    "[" + e.type().displayName + "] Dmg: "
                    + e.damageMin() + "-" + e.damageMax()
                    + " | ExpDmg: " + e.explosionDamageMin() + "-" + e.explosionDamageMax()
                    + " | Rad: " + e.explosionRadiusMin() + "-" + e.explosionRadiusMax()
                    + (e.type() == ShellType.SMOKE
                        ? " | Color: #" + Integer.toHexString(e.effectiveSmokeColor())
                        : ""))
                    .withStyle(ChatFormatting.WHITE), false);
        }

        // Uses
        if (p.maxUses() > 0) {
            src.sendSuccess(() -> Component.literal(
                    "Uses: " + p.usesLeft() + "/" + p.maxUses()
                    + (p.isExhausted() ? " [EXHAUSTED]" : ""))
                    .withStyle(p.isExhausted() ? ChatFormatting.RED : ChatFormatting.GREEN), false);
        } else {
            src.sendSuccess(() -> Component.literal(
                    "Uses: unlimited").withStyle(ChatFormatting.GREEN), false);
        }

        // Barrage status
        if (StrikeTracker.isActive(uuid)) {
            Optional<BarrageStatus> stOpt = StrikeTracker.getStatus(uuid, tick);
            if (stOpt.isPresent()) {
                BarrageStatus s = stOpt.get();
                src.sendSuccess(() -> Component.literal(
                        "Barrage: ACTIVE | " + s.shellsProcessed() + "/" + s.totalShells()
                        + " done | ~" + s.estimatedSecondsRemaining() + "s left")
                        .withStyle(ChatFormatting.RED), false);
            }
        } else {
            src.sendSuccess(() -> Component.literal(
                    "Barrage: inactive").withStyle(ChatFormatting.GRAY), false);
        }

        // Cooldown status
        if (StrikeCooldownTracker.isOnCooldown(uuid, tick)) {
            int sec = StrikeCooldownTracker.getRemainingSeconds(uuid, tick);
            src.sendSuccess(() -> Component.literal(
                    "Cooldown: " + sec + "s remaining")
                    .withStyle(ChatFormatting.YELLOW), false);
        } else {
            src.sendSuccess(() -> Component.literal(
                    "Cooldown: none").withStyle(ChatFormatting.GRAY), false);
        }

        // Server state
        src.sendSuccess(() -> Component.literal(
                "Server tick: " + tick
                + " | Global active: " + StrikeRegistry.getActive()
                + "/" + SbwGameRules.getLimit(src.getServer()))
                .withStyle(ChatFormatting.DARK_GRAY), false);

        return 1;
    }

    // =====================================================================
    // Utility
    // =====================================================================

    /**
     * Casts a ray from the player's eye position to find a target block.
     *
     * @param player the aiming player
     * @return hit location, or null if no block in range
     */
    @Nullable
    private static Vec3 resolveTarget(@Nonnull ServerPlayer player) {
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getLookAngle().scale(300.0));
        BlockHitResult hit = player.level().clip(new ClipContext(
                eye, end, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, player));
        return (hit.getType() == HitResult.Type.MISS) ? null : hit.getLocation();
    }
}
