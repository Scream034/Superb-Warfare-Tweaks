package com.paralax.sbwtweaks.mixin;

import com.atsuishio.superbwarfare.entity.projectile.FastThrowableProjectile;
import com.paralax.sbwtweaks.core.MuzzleFlashHelper;
import com.paralax.sbwtweaks.core.MuzzleFlashHelper.FlashParams;
import com.paralax.sbwtweaks.core.ProjectileLightHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = FastThrowableProjectile.class, remap = false)
public abstract class FastProjectileMixin {

    @Inject(method = "m_8119_", at = @At("HEAD"), remap = false)
    private void sbwtweaks$onFastTick(CallbackInfo ci) {
        Entity self = (Entity) (Object) this;
        Level level = self.level();
        if (!level.isClientSide()) return;

        // ---- Tick 1: вспышка запуска ----
        if (self.tickCount == 1) {
            Entity owner = ((FastThrowableProjectile) (Object) this).getOwner();
            boolean isLocal = (owner == Minecraft.getInstance().player);

            // Ракеты/снаряды — своя вспышка запуска (сопло), для всех включая себя
            FlashParams launchFlash = ProjectileLightHelper.getLaunchFlash(self);
            if (launchFlash != null) {
                Vec3 pos = self.position();
                Vec3 dir = self.getDeltaMovement();
                MuzzleFlashHelper.spawnFlashDirectional(pos, dir, launchFlash);
            }

            // Для снарядов без своей вспышки (гранаты и т.п.) — берём из оружия владельца
            if (launchFlash == null && !isLocal && owner instanceof LivingEntity living) {
                FlashParams gunFlash = MuzzleFlashHelper.calculateFromOwner(living);
                if (gunFlash != null) {
                    MuzzleFlashHelper.spawnFlashDirectional(
                            self.position(), self.getDeltaMovement(), gunFlash);
                }
            }
        }

        // ---- Каждый тик: свечение в полёте ----
        ProjectileLightHelper.emitTrailLight(self);
    }
}