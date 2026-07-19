package com.paralax.sbwtweaks.mixin;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.BlockLightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.paralax.sbwtweaks.lighting.LightPositionRegistry;

@Mixin(BlockLightEngine.class)
public abstract class LightEngineMixin {

    @Inject(method = "m_284436_", at = @At("HEAD"), cancellable = true, remap = false)
    private void sbwtweaks$injectLight(long packedPos, BlockState state,
                                        CallbackInfoReturnable<Integer> cir) {
        int level = LightPositionRegistry.getLevel(packedPos);
        if (level > 0) {
            cir.setReturnValue(level);
        }
    }
}