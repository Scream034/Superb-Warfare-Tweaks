package com.paralax.sbwtweaks.artillery;

import com.paralax.sbwtweaks.SbwTweaks;
import com.paralax.sbwtweaks.init.ModItems;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.UUID;

/**
 * Assigns unique UUIDs to strike designators on inventory entry.
 */
@Mod.EventBusSubscriber(modid = SbwTweaks.MOD_ID)
public final class InventoryTickHandler {

    private InventoryTickHandler() {
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (event.player.level().isClientSide()) return;

        Player player = event.player;
        Inventory inv = player.getInventory();

        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.isEmpty()) continue;
            if (!stack.is(ModItems.STRIKE_DESIGNATOR.get())) continue;

            CompoundTag tag = stack.getTag();
            if (tag == null) continue;
            if (!tag.contains(StrikeNbtReader.KEY_ROOT, 10)) continue;
            if (tag.contains(StrikeNbtReader.KEY_UUID, 11)) continue;

            UUID uuid = UUID.randomUUID();
            tag.putUUID(StrikeNbtReader.KEY_UUID, uuid);

            SbwTweaks.LOGGER.debug(
                    "[SBW Tweaks] Assigned UUID {} to designator in slot {} for '{}'",
                    uuid, i, player.getName().getString());
        }
    }
}