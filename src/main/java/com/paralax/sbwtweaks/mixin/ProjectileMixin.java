package com.paralax.sbwtweaks.mixin;

import com.atsuishio.superbwarfare.entity.projectile.ProjectileEntity;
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
 * Mixin to inject launch flashes and flying trails for standard bullet projectiles.
 */
@SuppressWarnings("null")
@Mixin(value = ProjectileEntity.class, remap = false)
public abstract class ProjectileMixin {

    @Inject(method = "m_8119_", at = @At("HEAD"), remap = false)
    private void sbwtweaks$onTick(CallbackInfo ci) {
        ProjectileEntity self = (ProjectileEntity) (Object) this;
        Level level = self.level();
        if (!level.isClientSide()) return;

        // ---- Tick 1: Muzzle Flash (Other Players Only) ----
        if (self.tickCount == 1) {
            Entity owner = self.getOwner();
            if (owner != Minecraft.getInstance().player
                    && owner instanceof LivingEntity living) {
                FlashParams params = MuzzleFlashHelper.calculateFromOwner(living);
                if (params != null) {
                    Vec3 pos = self.position();
                    Vec3 dir = self.getDeltaMovement();
                    MuzzleFlashHelper.spawnFlashDirectional(pos, dir, params);
                }
            }
        }

        // ---- Every Tick: Flying Tracer Trail Light ----
        ProjectileLightHelper.emitTrailLight(self);
    }
}