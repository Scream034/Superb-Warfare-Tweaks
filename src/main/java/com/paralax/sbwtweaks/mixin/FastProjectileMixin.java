package com.paralax.sbwtweaks.mixin;

import com.atsuishio.superbwarfare.entity.projectile.FastThrowableProjectile;
import com.paralax.sbwtweaks.lighting.MuzzleFlashHelper;
import com.paralax.sbwtweaks.lighting.ProjectileLightHelper;
import com.paralax.sbwtweaks.lighting.MuzzleFlashHelper.FlashParams;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Mixin to inject launch flashes and flying trails for fast-moving rocket projectiles.
 */
@SuppressWarnings("null")
@Mixin(value = FastThrowableProjectile.class, remap = false)
public abstract class FastProjectileMixin {

    @Inject(method = "m_8119_", at = @At("HEAD"), remap = false)
    private void sbwtweaks$onFastTick(CallbackInfo ci) {
        Entity self = (Entity) (Object) this;
        Level level = self.level();
        if (!level.isClientSide()) return;

        // ---- Tick 1: Launch Flash ----
        if (self.tickCount == 1) {
            Entity owner = ((FastThrowableProjectile) (Object) this).getOwner();
            boolean isLocal = (owner == Minecraft.getInstance().player);

            // Rockets / shells spawn their own specific nozzle launch flash
            FlashParams launchFlash = ProjectileLightHelper.getLaunchFlash(self);
            if (launchFlash != null) {
                Vec3 pos = self.position();
                Vec3 dir = self.getDeltaMovement();
                MuzzleFlashHelper.spawnFlashDirectional(pos, dir, launchFlash);
            }

            // For generic fast projectiles (grenades), inherit parameters from owner weapon
            if (launchFlash == null && !isLocal && owner instanceof LivingEntity living) {
                FlashParams gunFlash = MuzzleFlashHelper.calculateFromOwner(living);
                if (gunFlash != null) {
                    MuzzleFlashHelper.spawnFlashDirectional(
                            self.position(), self.getDeltaMovement(), gunFlash);
                }
            }
        }

        // ---- Every Tick: Flying Trail Light ----
        ProjectileLightHelper.emitTrailLight(self);
    }
}