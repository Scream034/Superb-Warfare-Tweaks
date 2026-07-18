package com.paralax.sbwtweaks.core;

import com.atsuishio.superbwarfare.entity.projectile.MortarShellEntity;
import com.atsuishio.superbwarfare.init.ModEntities;
import com.paralax.sbwtweaks.SbwTweaks;
import com.paralax.sbwtweaks.core.strike.StrikeConfig;
import com.paralax.sbwtweaks.core.strike.StrikePresetData;
import com.paralax.sbwtweaks.core.strike.StrikePresetLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.*;

/**
 * Handles artillery strike mechanics, including player input detection,
 * strike presets, projectile scheduling, and spawning mortar shells.
 */
@SuppressWarnings("null")
@Mod.EventBusSubscriber(modid = SbwTweaks.MOD_ID)
public final class ArtilleryStrikeHandler {

    private ArtilleryStrikeHandler() {
    }

    private static final double MAX_AIM_DISTANCE = 300.0;
    private static final int COOLDOWN_TICKS = 400;
    private static final String NBT_PRESET = "SbwStrikePreset";

    /**
     * Represents a scheduled mortar shell pending to be spawned.
     */
    private static final class PendingShell {
        @Nonnull
        final ServerLevel level;
        final double x, y, z;
        final double vx, vy, vz;
        final float damage;
        final float expDmg;
        final float expRad;
        final long spawnTick;
        @Nullable
        final UUID ownerUUID;

        PendingShell(
                @Nonnull ServerLevel level,
                double x, double y, double z,
                double vx, double vy, double vz,
                float damage, float expDmg, float expRad,
                long spawnTick, @Nullable UUID ownerUUID) {
            this.level = level;
            this.x = x;
            this.y = y;
            this.z = z;
            this.vx = vx;
            this.vy = vy;
            this.vz = vz;
            this.damage = damage;
            this.expDmg = expDmg;
            this.expRad = expRad;
            this.spawnTick = spawnTick;
            this.ownerUUID = ownerUUID;
        }
    }

    private static final List<PendingShell> PENDING = new ArrayList<>(128);
    private static long serverTick = 0;

    /**
     * Listens for player right-clicks with a Clock item to cycle presets or trigger a strike.
     */
    @SubscribeEvent
    public static void onRightClick(PlayerInteractEvent.RightClickItem event) {
        Player player = event.getEntity();
        Level level = player.level();

        if (level.isClientSide())
            return;

        ItemStack stack = event.getItemStack();
        if (!stack.is(Items.CLOCK))
            return;

        if (player.isShiftKeyDown()) {
            if (player.getCooldowns().isOnCooldown(Items.CLOCK))
                return;
            fire(player, stack, level);
        } else {
            StrikePresetData current = getPreset(stack);
            StrikePresetData next = StrikePresetLoader.getNext(current.id);
            setPreset(stack, next);
            showPresetHud(player, next);
            event.setCanceled(true);
        }
    }

    /**
     * Executes the artillery strike sequence targeting the block the player is looking at.
     */
    private static void fire(Player player, ItemStack stack, Level level) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        Vec3 end = eye.add(look.scale(MAX_AIM_DISTANCE));

        BlockHitResult hit = level.clip(new ClipContext(
                eye, end,
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                player));

        if (hit.getType() == HitResult.Type.MISS) {
            player.displayClientMessage(
                    Component.literal("✘ Нет цели в радиусе " + (int) MAX_AIM_DISTANCE + "м")
                            .withStyle(ChatFormatting.RED),
                    true);
            return;
        }

        StrikePresetData preset = getPreset(stack);
        Vec3 target = hit.getLocation();
        double dist = player.position().distanceTo(target);

        if (level instanceof ServerLevel serverLevel) {
            scheduleStrike(serverLevel, target, player, preset.toConfig());
        }

        MutableComponent msg = Component.literal("")
                .append(Component.literal("☠ " + preset.displayName)
                        .withStyle(ChatFormatting.DARK_RED, ChatFormatting.BOLD))
                .append(Component.literal(" | " + preset.shellCount + " снар.")
                        .withStyle(ChatFormatting.RED))
                .append(Component.literal(" | " + (int) dist + "м")
                        .withStyle(ChatFormatting.YELLOW));

        player.displayClientMessage(msg, true);

        BlockPos soundPos = player.blockPosition();
        level.playSound(
                null, soundPos,
                SoundEvents.BELL_BLOCK, SoundSource.PLAYERS,
                2.0f, 0.5f);
        player.getCooldowns().addCooldown(Items.CLOCK, COOLDOWN_TICKS);
    }

    /**
     * Schedules waves of artillery shells to be spawned over time around a target location.
     */
    public static void scheduleStrike(
            @Nonnull ServerLevel level,
            @Nonnull Vec3 target,
            @Nullable Entity owner,
            @Nonnull StrikeConfig cfg) {
        Random rng = new Random();
        UUID ownerUUID = (owner != null) ? owner.getUUID() : null;

        int waves = cfg.wavesMin() + rng.nextInt(
                Math.max(1, cfg.wavesMax() - cfg.wavesMin() + 1));

        List<Vec3> offsets = cfg.pattern().generate(cfg.shellCount(), cfg.spread(), rng);

        int base = cfg.shellCount() / waves;
        int extra = cfg.shellCount() % waves;
        int idx = 0;

        for (int w = 0; w < waves && idx < offsets.size(); w++) {
            double waveCenter = ((double) w + 0.5) / waves * cfg.durationTicks();
            int shellsInWave = base + (w < extra ? 1 : 0);

            for (int s = 0; s < shellsInWave && idx < offsets.size(); s++, idx++) {
                Vec3 off = offsets.get(idx);

                long delay = (long) (waveCenter + rng.nextGaussian() * 3.5);
                delay = Math.max(0, Math.min(delay, cfg.durationTicks()));

                double height = cfg.spawnHeightMin()
                        + rng.nextDouble() * (cfg.spawnHeightMax() - cfg.spawnHeightMin());

                double spawnX = target.x + off.x;
                double spawnY = target.y + height;
                double spawnZ = target.z + off.z;

                double drift = 0.012;
                double vx = -off.x * drift + (rng.nextDouble() - 0.5) * 0.12;
                double vy = -(1.0 + rng.nextDouble() * 1.2);
                double vz = -off.z * drift + (rng.nextDouble() - 0.5) * 0.12;

                float dmg = lerp(cfg.damageMin(), cfg.damageMax(), rng);
                float expDmg = lerp(cfg.explosionDamageMin(), cfg.explosionDamageMax(), rng);
                float expRad = lerp(cfg.explosionRadiusMin(), cfg.explosionRadiusMax(), rng);

                PENDING.add(new PendingShell(
                        level, spawnX, spawnY, spawnZ,
                        vx, vy, vz, dmg, expDmg, expRad,
                        serverTick + delay, ownerUUID));
            }
        }

        PENDING.sort(Comparator.comparingLong(sh -> sh.spawnTick));
    }

    /**
     * Updates scheduled strikes on the server tick.
     */
    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END)
            return;
        serverTick++;
        if (PENDING.isEmpty())
            return;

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

    /**
     * Spawns a scheduled shell entity in the world if the target chunk is loaded.
     */
    private static void spawnShell(@Nonnull PendingShell p) {
        BlockPos checkPos = BlockPos.containing(p.x, p.y, p.z);
        if (!p.level.isLoaded(checkPos))
            return;

        MortarShellEntity shell = new MortarShellEntity(
                ModEntities.MORTAR_SHELL.get(), p.level);
        shell.setPos(p.x, p.y, p.z);
        shell.setDeltaMovement(p.vx, p.vy, p.vz);
        shell.setDamage(p.damage);
        shell.setExplosionDamage(p.expDmg);
        shell.setExplosionRadius(p.expRad);

        UUID ownerUUID = p.ownerUUID;
        if (ownerUUID != null) {
            Entity owner = p.level.getPlayerByUUID(ownerUUID);
            if (owner != null) {
                shell.setOwner(owner);
            }
        }

        p.level.addFreshEntity(shell);
    }

    /**
     * Retrieves the active strike preset stored in the item stack's NBT data.
     */
    @Nonnull
    private static StrikePresetData getPreset(@Nonnull ItemStack stack) {
        CompoundTag tag = stack.getOrCreateTag();
        String id = tag.getString(NBT_PRESET);
        if (id.isEmpty()) {
            return StrikePresetLoader.getFallback();
        }
        return StrikePresetLoader.getById(id)
                .orElseGet(StrikePresetLoader::getFallback);
    }

    /**
     * Writes the selected strike preset into the item stack's NBT data.
     */
    private static void setPreset(@Nonnull ItemStack stack, @Nonnull StrikePresetData preset) {
        stack.getOrCreateTag().putString(NBT_PRESET, preset.id);
    }

    /**
     * Displays information about the selected strike preset on the player's action bar.
     */
    private static void showPresetHud(@Nonnull Player player, @Nonnull StrikePresetData preset) {
        MutableComponent msg = Component.literal("")
                .append(Component.literal("【" + preset.displayName + "】 ")
                        .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
                .append(Component.literal(preset.shellCount + " снар. | ")
                        .withStyle(ChatFormatting.YELLOW))
                .append(Component.literal("R:" + (int) preset.spread + "б | ")
                        .withStyle(ChatFormatting.AQUA))
                .append(Component.literal(preset.pattern)
                        .withStyle(ChatFormatting.GREEN));
        player.displayClientMessage(msg, true);
    }

    private static float lerp(float min, float max, @Nonnull Random rng) {
        return min + rng.nextFloat() * (max - min);
    }

    /**
     * Clears pending shells and resets the internal tick counter.
     */
    public static void clear() {
        PENDING.clear();
        serverTick = 0;
    }
}