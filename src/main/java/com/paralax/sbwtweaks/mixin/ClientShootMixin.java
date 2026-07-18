package com.paralax.sbwtweaks.mixin;

import com.atsuishio.superbwarfare.event.ClientEventHandler;
import com.paralax.sbwtweaks.core.MuzzleFlashHelper;
import com.paralax.sbwtweaks.core.MuzzleFlashHelper.FlashParams;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ClientEventHandler.class, remap = false)
public abstract class ClientShootMixin {

    @Inject(method = "handleClientShoot", at = @At("HEAD"), remap = false)
    private void sbwtweaks$onShoot(CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return;

        ItemStack stack = player.getMainHandItem();

        // calculateFromStack вернёт null для лука/тазера/repair tool
        FlashParams params = MuzzleFlashHelper.calculateFromStack(stack);
        if (params == null) return;

        Vec3 look = player.getLookAngle();
        Vec3 pos = player.getEyePosition();

        MuzzleFlashHelper.spawnFlashDirectional(pos, look, params);
    }
}