package com.paralax.sbwtweaks.core;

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

@Mod.EventBusSubscriber(modid = SbwTweaks.MOD_ID, value = Dist.CLIENT)
public final class ClientTickHandler {

    private ClientTickHandler() {}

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

        // LongIterator — без боксинга, O(1) per element
        LongIterator it = LightPositionRegistry.activeIterator();
        while (it.hasNext()) {
            engine.checkBlock(BlockPos.of(it.nextLong()));
        }

        LightPositionRegistry.tick();
    }
}