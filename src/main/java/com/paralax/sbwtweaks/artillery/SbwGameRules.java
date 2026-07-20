package com.paralax.sbwtweaks.artillery;

import com.paralax.sbwtweaks.SbwTweaks;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.GameRules;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Registers mod-specific game rules via Forge's FMLCommonSetupEvent.
 *
 * <p>In Forge 1.20.1 there is no {@code RegisterGameRulesEvent}.
 * Game rules must be registered by calling {@link GameRules#register} during
 * common setup, before the server constructs its first {@link GameRules} instance.
 *
 * <p>Registered rules:
 * <ul>
 *   <li>{@code sbwMaxConcurrentStrikes} — maximum number of simultaneously active
 *       artillery barrages on the server. Set to {@code 0} to fully disable
 *       all player- and command-triggered strikes.</li>
 * </ul>
 *
 * <p>Usage:
 * <pre>
 *   /gamerule sbwMaxConcurrentStrikes 3
 *   /gamerule sbwMaxConcurrentStrikes 0
 * </pre>
 */
@Mod.EventBusSubscriber(modid = SbwTweaks.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class SbwGameRules {

    private SbwGameRules() {}

    /**
     * Key for the maximum concurrent strikes gamerule.
     * Initialized during {@link FMLCommonSetupEvent}; safe to use from that
     * point forward on both logical sides.
     */
    public static GameRules.Key<GameRules.IntegerValue> MAX_CONCURRENT_STRIKES;

    /**
     * Registers all mod gamerules.
     *
     * <p>Must run before the server creates its first {@link GameRules} instance,
     * which FMLCommonSetupEvent guarantees.
     */
    @SubscribeEvent
    public static void onCommonSetup(FMLCommonSetupEvent event) {
        // enqueueWork ensures thread-safe access to GameRules static state
        event.enqueueWork(() -> {
            MAX_CONCURRENT_STRIKES = GameRules.register(
                    "sbwMaxConcurrentStrikes",
                    GameRules.Category.MISC,
                    GameRules.IntegerValue.create(3)
            );
            SbwTweaks.LOGGER.info(
                    "[SBW Tweaks] Registered gamerule 'sbwMaxConcurrentStrikes' (default: 3).");
        });
    }

    /**
     * Returns the current limit from the server's active game rules.
     *
     * @param server the active server instance; if {@code null}, returns {@code 0}
     * @return the configured limit, or {@code 0} when strikes should be disabled
     */
    public static int getLimit(MinecraftServer server) {
        if (server == null || MAX_CONCURRENT_STRIKES == null) return 0;
        return server.getGameRules().getInt(MAX_CONCURRENT_STRIKES);
    }
}