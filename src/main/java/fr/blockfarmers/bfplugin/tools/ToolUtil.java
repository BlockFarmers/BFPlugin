package fr.blockfarmers.bfplugin.tools;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.Collection;
import java.util.Map;

final class ToolUtil {

    private ToolUtil() {
    }

    static boolean isPlain(ItemStack item) {
        return item != null && !item.getType().isAir() && !item.hasItemMeta()
                && item.getType().getMaxDurability() == 0;
    }

    static boolean giveOrDrop(Player player, Collection<ItemStack> items) {
        if (items.isEmpty()) {
            return false;
        }
        Map<Integer, ItemStack> leftovers = player.getInventory().addItem(items.toArray(new ItemStack[0]));
        for (ItemStack leftover : leftovers.values()) {
            player.getWorld().dropItem(player.getLocation(), leftover);
        }
        return !leftovers.isEmpty();
    }
}
