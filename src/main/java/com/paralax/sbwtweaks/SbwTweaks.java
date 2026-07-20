package com.paralax.sbwtweaks;

import com.paralax.sbwtweaks.init.ModItems;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Main entry point for SBW Tweaks.
 */
@Mod(SbwTweaks.MOD_ID)
public class SbwTweaks {

    public static final String MOD_ID = "sbw_tweaks";
    public static final Logger LOGGER = LogManager.getLogger(MOD_ID);

    public SbwTweaks() {
        ModItems.register(FMLJavaModLoadingContext.get().getModEventBus());
        LOGGER.info("[SBW Tweaks] Initialized.");
    }
}