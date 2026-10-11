package fr.blockfarmers.bfplugin.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

public final class ItemUtil {

    private ItemUtil() {
    }

    public static Component name(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            if (meta.hasDisplayName()) {
                Component custom = meta.displayName();
                if (custom != null) {
                    return custom;
                }
            }
            if (meta.hasItemName()) {
                return meta.itemName();
            }
        }
        return Component.translatable(item.translationKey());
    }

    public static List<ItemStack> split(ItemStack model, int amount) {
        List<ItemStack> stacks = new ArrayList<>();
        int max = Math.max(1, model.getMaxStackSize());
        int remaining = amount;
        while (remaining > 0) {
            int size = Math.min(max, remaining);
            ItemStack stack = model.clone();
            stack.setAmount(size);
            stacks.add(stack);
            remaining -= size;
        }
        return stacks;
    }

    public static ItemStack[] copyStorage(PlayerInventory inventory) {
        ItemStack[] source = inventory.getStorageContents();
        ItemStack[] copy = new ItemStack[source.length];
        for (int i = 0; i < source.length; i++) {
            copy[i] = source[i] == null ? null : source[i].clone();
        }
        return copy;
    }

    public static boolean simulateAdd(ItemStack[] contents, ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return true;
        }
        int max = Math.max(1, item.getMaxStackSize());

        int remaining = item.getAmount();
        for (ItemStack slot : contents) {
            if (slot == null || slot.getType().isAir()) {
                remaining -= max;
            } else if (slot.isSimilar(item) && slot.getAmount() < max) {
                remaining -= max - slot.getAmount();
            }
            if (remaining <= 0) {
                break;
            }
        }
        if (remaining > 0) {
            return false;
        }

        remaining = item.getAmount();
        for (ItemStack slot : contents) {
            if (remaining <= 0) {
                break;
            }
            if (slot != null && !slot.getType().isAir() && slot.isSimilar(item) && slot.getAmount() < max) {
                int added = Math.min(max - slot.getAmount(), remaining);
                slot.setAmount(slot.getAmount() + added);
                remaining -= added;
            }
        }
        for (int i = 0; i < contents.length && remaining > 0; i++) {
            if (contents[i] == null || contents[i].getType().isAir()) {
                int size = Math.min(max, remaining);
                ItemStack placed = item.clone();
                placed.setAmount(size);
                contents[i] = placed;
                remaining -= size;
            }
        }
        return true;
    }

    public static boolean fitsAll(PlayerInventory inventory, Collection<ItemStack> items) {
        ItemStack[] simulation = copyStorage(inventory);
        for (ItemStack item : items) {
            if (!simulateAdd(simulation, item)) {
                return false;
            }
        }
        return true;
    }

    @SuppressWarnings("deprecation")
    public static ItemStack button(ConfigurationSection section, Messages messages, TagResolver... resolvers) {
        Material material = Material.matchMaterial(section.getString("material", "STONE"));
        if (material == null || !material.isItem() || material.isAir()) {
            material = Material.BARRIER;
        }
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(messages.parseItem(section.getString("name", " "), resolvers));
            List<String> lore = section.getStringList("lore");
            if (!lore.isEmpty()) {
                meta.lore(lore.stream().map(line -> messages.parseItem(line, resolvers)).toList());
            }
            if (section.contains("custom-model-data")) {
                meta.setCustomModelData(section.getInt("custom-model-data"));
            }
            meta.addItemFlags(ItemFlag.values());
            item.setItemMeta(meta);
        }
        return item;
    }
}
