package com.paralax.sbwtweaks.mixin;

import com.atsuishio.superbwarfare.entity.projectile.FastThrowableProjectile;
import com.paralax.sbwtweaks.lighting.ProjectileLightHelper;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = FastThrowableProjectile.class, remap = false)
public abstract class RocketExplosionFlashMixin {

    @Inject(method = "causeExplode", at = @At("HEAD"), remap = false)
    private void sbwtweaks$onRocketExplode(Vec3 pos, CallbackInfo ci) {
        Entity self = (Entity) (Object) this;
        Level level = self.level();
        if (!level.isClientSide()) return;

        ProjectileLightHelper.emitExplosionFlash(self, pos);
    }
}