package com.paralax.sbwtweaks;

import net.minecraftforge.fml.common.Mod;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Main mod class for SBW Tweaks.
 */
@Mod(SbwTweaks.MOD_ID)
public class SbwTweaks {
    public static final String MOD_ID = "sbw_tweaks";
    public static final Logger LOGGER = LogManager.getLogger(MOD_ID);

    public SbwTweaks() {
        LOGGER.info("[SBW Tweaks] Mod initialized successfully.");
    }
}