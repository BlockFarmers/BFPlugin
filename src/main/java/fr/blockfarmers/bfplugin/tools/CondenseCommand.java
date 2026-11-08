package fr.blockfarmers.bfplugin.tools;

import fr.blockfarmers.bfplugin.BFPlugin;
import fr.blockfarmers.bfplugin.util.ItemUtil;
import fr.blockfarmers.bfplugin.util.Messages;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class CondenseCommand implements TabExecutor {
    private static final String PERM = "bfplugin.condense";
    private static final int MAX_PASSES = 4;

    private record Conversion(Material input, int amount, Material result) {
    }

    private final BFPlugin plugin;
    private final Messages messages;

    public CondenseCommand(BFPlugin plugin) {
        this.plugin = plugin;
        this.messages = plugin.messages();
    }

    private List<Conversion> conversions() {
        List<Conversion> list = new ArrayList<>();
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("condense.recipes");
        if (section == null) {
            return list;
        }
        for (String key : section.getKeys(false)) {
            Material input = Material.matchMaterial(key);
            Material result = Material.matchMaterial(section.getString(key + ".result", ""));
            int amount = section.getInt(key + ".amount", 9);
            if (input == null || result == null || !input.isItem() || !result.isItem() || amount < 1) {
                plugin.getLogger().warning("condense.recipes." + key + " invalide, ignoré.");
                continue;
            }
            list.add(new Conversion(input, amount, result));
        }
        return list;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            messages.send(sender, "player-only");
            return true;
        }
        if (!player.hasPermission(PERM)) {
            messages.send(player, "no-permission");
            return true;
        }

        List<Conversion> conversions = conversions();
        PlayerInventory inventory = player.getInventory();
        Map<Material, Integer> produced = new LinkedHashMap<>();
        boolean dropped = false;

        for (int pass = 0; pass < MAX_PASSES; pass++) {
            boolean changed = false;
            for (Conversion conversion : conversions) {
                int blocks = condense(inventory, conversion);
                if (blocks == 0) {
                    continue;
                }
                changed = true;
                produced.merge(conversion.result(), blocks, Integer::sum);
                Material input = conversion.input();
                Integer previous = produced.get(input);
                if (previous != null) {
                    int remaining = previous - blocks * conversion.amount();
                    if (remaining > 0) {
                        produced.put(input, remaining);
                    } else {
                        produced.remove(input);
                    }
                }
                dropped |= ToolUtil.giveOrDrop(player,
                        ItemUtil.split(new ItemStack(conversion.result()), blocks));
            }
            if (!changed) {
                break;
            }
        }

        if (produced.isEmpty()) {
            messages.send(player, "condense-nothing");
            return true;
        }
        int total = produced.values().stream().mapToInt(Integer::intValue).sum();
        messages.send(player, "condense-done", Placeholder.unparsed("amount", String.valueOf(total)));
        if (dropped) {
            messages.send(player, "items-dropped");
        }
        return true;
    }

    /** Retire les objets nécessaires de l'inventaire et renvoie le nombre de blocs à donner. */
    private int condense(PlayerInventory inventory, Conversion conversion) {
        ItemStack[] contents = inventory.getStorageContents();
        int count = 0;
        for (ItemStack item : contents) {
            if (item != null && item.getType() == conversion.input() && ToolUtil.isPlain(item)) {
                count += item.getAmount();
            }
        }
        int blocks = count / conversion.amount();
        if (blocks == 0) {
            return 0;
        }
        int toRemove = blocks * conversion.amount();
        for (int i = contents.length - 1; i >= 0 && toRemove > 0; i--) {
            ItemStack item = contents[i];
            if (item == null || item.getType() != conversion.input() || !ToolUtil.isPlain(item)) {
                continue;
            }
            int taken = Math.min(item.getAmount(), toRemove);
            toRemove -= taken;
            if (taken == item.getAmount()) {
                contents[i] = null;
            } else {
                item.setAmount(item.getAmount() - taken);
            }
        }
        inventory.setStorageContents(contents);
        return blocks;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String alias, @NotNull String[] args) {
        return List.of();
    }
}
