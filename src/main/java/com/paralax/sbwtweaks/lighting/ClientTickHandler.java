package com.paralax.sbwtweaks.lighting;

import com.paralax.sbwtweaks.SbwTweaks;
import it.unimi.dsi.fastutil.longs.LongIterator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Handles client-side ticks to process and update dynamic block lighting sources.
 */
@SuppressWarnings("null")
@Mod.EventBusSubscriber(modid = SbwTweaks.MOD_ID, value = Dist.CLIENT)
public final class ClientTickHandler {

    private ClientTickHandler() {}

    /**
     * Triggers light engine updates for active dynamic light sources at the end of each client tick.
     */
    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;

        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        if (LightPositionRegistry.isEmpty()) {
            LightPositionRegistry.tick();
            return;
        }

        LevelLightEngine engine = level.getLightEngine();

        // Optimized primitive long iterator avoiding object boxing overhead
        LongIterator it = LightPositionRegistry.activeIterator();
        while (it.hasNext()) {
            engine.checkBlock(BlockPos.of(it.nextLong()));
        }

        LightPositionRegistry.tick();
    }
}