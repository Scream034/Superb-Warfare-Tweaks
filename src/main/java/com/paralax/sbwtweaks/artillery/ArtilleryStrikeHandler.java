package com.paralax.sbwtweaks.artillery;

import com.atsuishio.superbwarfare.entity.projectile.MortarShellEntity;
import com.atsuishio.superbwarfare.init.ModEntities;
import com.paralax.sbwtweaks.SbwTweaks;
import com.paralax.sbwtweaks.artillery.ballistic.BallisticCalculator;
import com.paralax.sbwtweaks.artillery.ballistic.BallisticResult;
import com.paralax.sbwtweaks.artillery.pattern.ShellMixEntry;
import com.paralax.sbwtweaks.artillery.pattern.ShellType;
import com.paralax.sbwtweaks.artillery.pattern.StrikeConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Server-side shell scheduling and spawning engine with ballistic trajectory support.
 *
 * <p>This class is purely the "backend" — it schedules shells and spawns them.
 * All player interaction logic lives in {@link StrikeDesignatorItem}.
 * Command-triggered strikes use {@link com.paralax.sbwtweaks.artillery.command.StrikeCommand}.
 *
 * <h2>Chunk loading</h2>
 * <p>Ballistic shells spawn at distant positions (potentially hundreds of blocks
 * from the target). The handler temporarily force-loads the spawn chunk so the
 * entity can be created, then unloads it after a short delay. Once spawned,
 * the shell's built-in {@code forceLoadChunk()} mechanism keeps chunks along
 * its flight path loaded automatically.
 *
 * <h2>Ballistic trajectory</h2>
 * <p>Each shell spawns at a computed position determined by azimuth, flight distance,
 * and spawn height. The initial velocity is solved so that the discrete physics
 * simulation (gravity = 0.05 b/t², no drag) brings the shell to the target after
 * the computed number of flight ticks.
 *
 * <h2>Burst mechanics</h2>
 * <p>When {@code burstSize > 1}, multiple shells are grouped into waves.
 * Each shell within a burst receives an independent random jitter delay
 * within {@code [burstJitterMin, burstJitterMax]} ticks relative to the
 * wave's base tick.
 *
 * <h2>Shell type selection</h2>
 * <p>For mixed barrages ({@code shell_mix}), each shell's type is selected
 * via weighted random from the configured entries. Each type carries its
 * own damage parameters and optional smoke color.
 *
 * @author paralax
 * @since 1.0.0
 */
@Mod.EventBusSubscriber(modid = SbwTweaks.MOD_ID)
public final class ArtilleryStrikeHandler {

    private ArtilleryStrikeHandler() {}

    /**
     * Internal container for a shell awaiting spawn at a scheduled tick.
     */
    private static final class PendingShell {
        @Nonnull final ServerLevel level;
        final double x, y, z;
        final double vx, vy, vz;
        final float damage, expDmg, expRad;
        final long spawnTick;
        @Nullable final UUID ownerUUID;
        @Nonnull final UUID strikeUUID;
        final boolean isLast;
        @Nonnull final ShellType shellType;
        final int smokeColor;

        PendingShell(@Nonnull ServerLevel level,
                     double x, double y, double z,
                     double vx, double vy, double vz,
                     float damage, float expDmg, float expRad,
                     long spawnTick, @Nullable UUID ownerUUID,
                     @Nonnull UUID strikeUUID, boolean isLast,
                     @Nonnull ShellType shellType, int smokeColor) {
            this.level = level; this.x = x; this.y = y; this.z = z;
            this.vx = vx; this.vy = vy; this.vz = vz;
            this.damage = damage; this.expDmg = expDmg; this.expRad = expRad;
            this.spawnTick = spawnTick; this.ownerUUID = ownerUUID;
            this.strikeUUID = strikeUUID; this.isLast = isLast;
            this.shellType = shellType; this.smokeColor = smokeColor;
        }
    }

    private static final List<PendingShell> PENDING = new ArrayList<>(512);
    private static long serverTick = 0L;

    /**
     * Chunks that were temporarily force-loaded for shell spawning.
     * Entries are stored as {@code (levelDimension + chunkPos)} keyed by
     * the tick at which they should be unforced.
     */
    private static final List<PendingUnforce> PENDING_UNFORCE = new ArrayList<>();

    /**
     * Ticks to keep a spawn chunk force-loaded after spawning a shell.
     * The shell's own {@code forceLoadChunk()} takes over within 1–2 ticks,
     * so 5 ticks provides a comfortable margin.
     */
    private static final int CHUNK_FORCE_DURATION = 5;

    /**
     * Tracks a chunk that needs to be un-force-loaded after a delay.
     */
    private record PendingUnforce(@Nonnull ServerLevel level, int chunkX, int chunkZ, long unforceTick) {}

    /**
     * Returns the current server tick for external use (cooldown, tracker).
     *
     * @return current global server tick
     */
    public static long getServerTick() {
        return serverTick;
    }

    /**
     * Schedules a fixed-interval barrage with ballistic trajectories,
     * burst support, and shell-type selection.
     *
     * <p>Caller must have already called {@link StrikeRegistry#tryAcquire}.
     *
     * <p>For each shell:
     * <ol>
     *   <li>Impact point = target + spread offset</li>
     *   <li>Azimuth, flight distance, spawn height randomized from config ranges</li>
     *   <li>{@link BallisticCalculator#compute} solves spawn position and velocity</li>
     *   <li>Shell type selected via weighted random</li>
     *   <li>Damage randomized within the selected type's range</li>
     * </ol>
     *
     * @param level         the server level to spawn shells in
     * @param target        the target position (center of the barrage)
     * @param owner         the entity that initiated the strike, or {@code null}
     * @param cfg           full strike configuration including ballistic params
     * @param intervalTicks ticks between each wave
     * @param strikeUUID    unique identifier for this barrage instance
     */
    public static void scheduleFixedIntervalStrike(
            @Nonnull ServerLevel level,
            @Nonnull Vec3 target,
            @Nullable Entity owner,
            @Nonnull StrikeConfig cfg,
            int intervalTicks,
            @Nonnull UUID strikeUUID) {

        Random rng = new Random();
        UUID ownerUUID = (owner != null) ? owner.getUUID() : null;
        List<Vec3> offsets = cfg.pattern().generate(cfg.shellCount(), cfg.spread(), rng);
        int total = offsets.size();
        int burstSize = cfg.burstSize();
        int jitterMin = cfg.burstJitterMin();
        int jitterMax = cfg.burstJitterMax();
        int jitterRange = Math.max(1, jitterMax - jitterMin + 1);

        // Compute expected end tick for the tracker
        int totalWaves = (total + burstSize - 1) / burstSize;
        long expectedEndTick = serverTick
                + (long) Math.max(0, totalWaves - 1) * intervalTicks
                + jitterMax;

        StrikeTracker.register(strikeUUID, ownerUUID, total, expectedEndTick, serverTick);

        int maxFlightTicks = 0;

        for (int i = 0; i < total; i++) {
            Vec3 off = offsets.get(i);

            // --- Impact point for this shell ---
            Vec3 impactPoint = target.add(off.x, 0, off.z);

            // --- Burst delay ---
            int wave = i / burstSize;
            long baseDelay = (long) wave * intervalTicks;
            int jitter = (jitterMax > 0) ? jitterMin + rng.nextInt(jitterRange) : 0;
            long delay = baseDelay + jitter;

            // --- Randomize ballistic parameters ---
            double azimuth = BallisticCalculator.randomAzimuth(
                    cfg.azimuthMin(), cfg.azimuthMax(), rng);
            double flightDist = cfg.flightDistMin()
                    + rng.nextDouble() * (cfg.flightDistMax() - cfg.flightDistMin());
            double spawnHeight = cfg.spawnHeightMin()
                    + rng.nextDouble() * (cfg.spawnHeightMax() - cfg.spawnHeightMin());

            // --- Compute ballistic trajectory ---
            BallisticResult ballistic = BallisticCalculator.compute(
                    impactPoint, azimuth, flightDist, spawnHeight, cfg.flightSpeed());

            maxFlightTicks = Math.max(maxFlightTicks, ballistic.flightTicks());

            // --- Select shell type via weighted random ---
            ShellMixEntry selectedType = selectWeightedType(cfg.shellTypes(), rng);

            // --- Randomize damage ---
            float damage = lerp(selectedType.damageMin(), selectedType.damageMax(), rng);
            float expDmg = lerp(selectedType.explosionDamageMin(), selectedType.explosionDamageMax(), rng);
            float expRad = lerp(selectedType.explosionRadiusMin(), selectedType.explosionRadiusMax(), rng);

            PENDING.add(new PendingShell(level,
                    ballistic.spawnPos().x, ballistic.spawnPos().y, ballistic.spawnPos().z,
                    ballistic.velocity().x, ballistic.velocity().y, ballistic.velocity().z,
                    damage, expDmg, expRad,
                    serverTick + delay, ownerUUID, strikeUUID, i == total - 1,
                    selectedType.type(), selectedType.effectiveSmokeColor()));
        }

        PENDING.sort(Comparator.comparingLong(sh -> sh.spawnTick));

        // Build log message
        String typeInfo = cfg.isMixed()
                ? cfg.shellTypes().size() + " types"
                : cfg.primaryShellType().type().displayName;

        SbwTweaks.LOGGER.info(
                "[SBW Tweaks] Scheduled {} shells over {}t at ({},{},{}) "
                + "pattern={} burst={} jitter={}-{} shellType={} "
                + "azimuth={} dist={}-{} speed={} height={}-{} maxFlight={}t uuid={}",
                total, (long) Math.max(0, totalWaves - 1) * intervalTicks,
                (int) target.x, (int) target.y, (int) target.z,
                cfg.pattern().name(), burstSize, jitterMin, jitterMax,
                typeInfo, cfg.azimuthDisplay(),
                (int) cfg.flightDistMin(), (int) cfg.flightDistMax(),
                String.format("%.1f", cfg.flightSpeed()),
                (int) cfg.spawnHeightMin(), (int) cfg.spawnHeightMax(),
                maxFlightTicks, strikeUUID);
    }

    /**
     * Selects a shell type entry from the weighted list using random roll.
     *
     * @param entries the weighted shell type entries (non-empty)
     * @param rng     random number generator
     * @return the selected entry
     */
    @Nonnull
    private static ShellMixEntry selectWeightedType(
            @Nonnull List<ShellMixEntry> entries, @Nonnull Random rng) {
        if (entries.size() == 1) return entries.get(0);

        int totalWeight = 0;
        for (ShellMixEntry e : entries) {
            totalWeight += e.weight();
        }

        int roll = rng.nextInt(totalWeight);
        int cumulative = 0;
        for (ShellMixEntry e : entries) {
            cumulative += e.weight();
            if (roll < cumulative) return e;
        }

        return entries.get(entries.size() - 1);
    }

    /**
     * Cancels all pending shells for a specific strike UUID.
     *
     * @param strikeUUID the UUID of the barrage to cancel
     */
    public static void cancelStrikeByUUID(@Nonnull UUID strikeUUID) {
        int removed = 0;
        boolean hadLast = false;

        Iterator<PendingShell> it = PENDING.iterator();
        while (it.hasNext()) {
            PendingShell shell = it.next();
            if (shell.strikeUUID.equals(strikeUUID)) {
                if (shell.isLast) hadLast = true;
                it.remove();
                removed++;
            }
        }

        StrikeTracker.clearByUUID(strikeUUID);
        if (hadLast || removed > 0) StrikeRegistry.release();

        SbwTweaks.LOGGER.info(
                "[SBW Tweaks] Cancelled strike UUID={} ({} shells removed)", strikeUUID, removed);
    }

    /**
     * Cancels all active strikes.
     */
    public static void cancelAll() {
        int count = PENDING.size();
        PENDING.clear();
        StrikeTracker.clear();
        StrikeRegistry.reset();
        SbwTweaks.LOGGER.info("[SBW Tweaks] All strikes cancelled ({} shells removed)", count);
    }

    /**
     * Processes the server tick: spawns shells, processes chunk unforce queue.
     *
     * @param event the server tick event
     */
    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        serverTick++;

        // --- Spawn pending shells ---
        if (!PENDING.isEmpty()) {
            Iterator<PendingShell> it = PENDING.iterator();
            while (it.hasNext()) {
                PendingShell shell = it.next();
                if (shell.spawnTick <= serverTick) {
                    spawnShell(shell);
                    it.remove();
                } else {
                    break;
                }
            }
        }

        // --- Process chunk unforce queue ---
        if (!PENDING_UNFORCE.isEmpty()) {
            Iterator<PendingUnforce> it = PENDING_UNFORCE.iterator();
            while (it.hasNext()) {
                PendingUnforce pu = it.next();
                if (pu.unforceTick <= serverTick) {
                    try {
                        pu.level.setChunkForced(pu.chunkX, pu.chunkZ, false);
                    } catch (Exception e) {
                        // Level may have been unloaded — safe to ignore
                    }
                    it.remove();
                }
            }
        }
    }

    /**
     * Cleans up all state on server shutdown.
     *
     * @param event the server stopping event
     */
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        PENDING.clear();
        PENDING_UNFORCE.clear();
        serverTick = 0L;
        StrikeRegistry.reset();
        StrikeTracker.clear();
        StrikeCooldownTracker.clear();
        ChargeTracker.clear();
        SbwTweaks.LOGGER.info("[SBW Tweaks] Server stopping — state cleared.");
    }

    /**
     * Spawns a single mortar shell entity with ballistic velocity and
     * type-specific configuration.
     *
     * <p>If the spawn chunk is not loaded, it is temporarily force-loaded
     * and scheduled for unloading after {@link #CHUNK_FORCE_DURATION} ticks.
     * The shell's own {@code forceLoadChunk()} mechanism keeps chunks along
     * its flight path loaded automatically once it exists.
     *
     * <p>The shell type is set BEFORE damage values so that
     * {@link MortarShellEntity#setType}'s automatic damage scaling
     * is overridden by our explicit values.
     *
     * @param p the pending shell data
     */
    private static void spawnShell(@Nonnull PendingShell p) {
        try {
            BlockPos checkPos = BlockPos.containing(p.x, p.y, p.z);

            // --- Force-load spawn chunk if needed ---
            ensureChunkLoaded(p.level, checkPos);

            MortarShellEntity shell = new MortarShellEntity(
                    ModEntities.MORTAR_SHELL.get(), p.level);
            shell.setPos(p.x, p.y, p.z);
            shell.setDeltaMovement(p.vx, p.vy, p.vz);

            // Set type FIRST — setType(SMOKE) divides internal damage by 10,
            // but our explicit setDamage/setExplosionDamage calls override that
            shell.setType(p.shellType.toEntityType());

            // Override with our configured values
            shell.setDamage(p.damage);
            shell.setExplosionDamage(p.expDmg);
            shell.setExplosionRadius(p.expRad);

            // Set smoke color for SMOKE and WP types
            if (p.shellType == ShellType.SMOKE || p.shellType == ShellType.WP) {
                int c = p.smokeColor;
                shell.setRGB(new float[]{
                        (float) ((c >> 16) & 0xFF),
                        (float) ((c >> 8) & 0xFF),
                        (float) (c & 0xFF)
                });
            }

            if (p.ownerUUID != null) {
                Entity owner = p.level.getPlayerByUUID(p.ownerUUID);
                if (owner != null) shell.setOwner(owner);
            }
            p.level.addFreshEntity(shell);
        } catch (Exception e) {
            SbwTweaks.LOGGER.error(
                    "[SBW Tweaks] Failed to spawn shell at ({},{},{}): {}",
                    String.format("%.0f", p.x),
                    String.format("%.0f", p.y),
                    String.format("%.0f", p.z),
                    e.getMessage());
        } finally {
            StrikeTracker.onShellProcessed(p.strikeUUID);
            if (p.isLast) StrikeRegistry.release();
        }
    }

    /**
     * Ensures the chunk containing the given position is loaded.
     *
     * <p>If the chunk is not currently loaded, it is force-loaded via
     * {@link ServerLevel#setChunkForced} and scheduled for automatic
     * un-forcing after {@link #CHUNK_FORCE_DURATION} ticks. This gives
     * the spawned shell entity enough time to begin its own chunk-loading
     * cycle via {@code ProjectileChunkSavedData.queueForceLoad()}.
     *
     * <p>Already force-loaded chunks are not touched to avoid breaking
     * other systems (e.g. {@code /forceload} command).
     *
     * @param level the server level
     * @param pos   the block position to ensure is loaded
     */
    private static void ensureChunkLoaded(@Nonnull ServerLevel level, @Nonnull BlockPos pos) {
        ChunkPos cp = new ChunkPos(pos);

        if (level.isLoaded(pos)) {
            return; // Already loaded, nothing to do
        }

        // Check if this chunk is already force-loaded by something else
        boolean alreadyForced = level.getForcedChunks().contains(cp.toLong());
        if (alreadyForced) {
            return; // Already force-loaded, don't interfere
        }

        // Temporarily force-load the chunk
        level.setChunkForced(cp.x, cp.z, true);

        // Schedule un-force after a short delay
        PENDING_UNFORCE.add(new PendingUnforce(
                level, cp.x, cp.z, serverTick + CHUNK_FORCE_DURATION));

        SbwTweaks.LOGGER.debug(
                "[SBW Tweaks] Temporarily force-loaded chunk ({},{}) for shell spawn",
                cp.x, cp.z);
    }

    /**
     * Linearly interpolates between min and max using a random float.
     *
     * @param min minimum value
     * @param max maximum value
     * @param rng random number generator
     * @return random value in [min, max]
     */
    private static float lerp(float min, float max, @Nonnull Random rng) {
        return min + rng.nextFloat() * (max - min);
    }
}
