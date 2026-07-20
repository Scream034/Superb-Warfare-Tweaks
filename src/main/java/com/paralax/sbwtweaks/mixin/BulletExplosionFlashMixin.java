package com.paralax.sbwtweaks.mixin;

import com.atsuishio.superbwarfare.entity.projectile.ProjectileEntity;
import com.paralax.sbwtweaks.lighting.ProjectileLightHelper;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Mixin to inject explosion lighting when standard bullet projectiles detonate.
 */
@SuppressWarnings("null")
@Mixin(value = ProjectileEntity.class, remap = false)
public abstract class BulletExplosionFlashMixin {

    @Inject(method = "explosionBullet", at = @At("HEAD"), remap = false)
    private void sbwtweaks$onBulletExplode(Entity projectile, Vec3 hitVec, CallbackInfo ci) {
        Entity self = (Entity) (Object) this;
        Level level = self.level();
        if (!level.isClientSide()) return;

        ProjectileLightHelper.emitExplosionFlash(self, hitVec);
    }
}