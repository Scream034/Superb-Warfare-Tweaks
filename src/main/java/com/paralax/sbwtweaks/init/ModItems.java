package com.paralax.sbwtweaks.init;

import com.paralax.sbwtweaks.SbwTweaks;
import com.paralax.sbwtweaks.artillery.StrikeDesignatorItem;
import net.minecraft.world.item.Item;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * Deferred registration of all mod items.
 */
public final class ModItems {

    private ModItems() {
    }

    private static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, SbwTweaks.MOD_ID);

    /**
     * The strike designator — a non-stackable hold-to-activate artillery controller.
     *
     * <p>All strike parameters are read from the item's {@code SbwStrike} NBT compound.
     * The item itself only provides the interaction mechanics (hold, charge, cancel).
     */
    public static final RegistryObject<Item> STRIKE_DESIGNATOR =
            ITEMS.register("strike_designator", StrikeDesignatorItem::new);

    /**
     * Must be called from the mod constructor to attach to the mod event bus.
     */
    public static void register(IEventBus bus) {
        ITEMS.register(bus);
        SbwTweaks.LOGGER.info("[SBW Tweaks] Item registration queued.");
    }
}
