package fr.blockfarmers.bfplugin.mail;

import fr.blockfarmers.bfplugin.BFPlugin;
import fr.blockfarmers.bfplugin.util.ItemUtil;
import fr.blockfarmers.bfplugin.util.Messages;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class MailMenu implements InventoryHolder {

    private final BFPlugin plugin;
    private final MailService service;
    private final Player player;
    private final Inventory inventory;
    private final int rows;

    private final Map<Integer, MailEntry> slotEntries = new HashMap<>();
    private List<MailEntry> entries = new ArrayList<>();
    private int page = 0;

    public MailMenu(BFPlugin plugin, MailService service, Player player) {
        this.plugin = plugin;
        this.service = service;
        this.player = player;
        FileConfiguration config = plugin.getConfig();
        this.rows = Math.max(2, Math.min(6, config.getInt("menu.rows", 6)));
        Component title = plugin.messages().parse(config.getString("menu.title", "Boîte aux lettres"));
        this.inventory = Bukkit.createInventory(this, rows * 9, title);
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }

    public Player getPlayer() {
        return player;
    }

    public List<MailEntry> getEntries() {
        return List.copyOf(entries);
    }

    public boolean isOpenFor(Player viewer) {
        return viewer.getOpenInventory().getTopInventory().getHolder(false) == this;
    }

    public void setEntries(List<MailEntry> newEntries) {
        this.entries = new ArrayList<>(newEntries);
        render();
    }

    private int perPage() {
        return (rows - 1) * 9;
    }

    private int pages() {
        return Math.max(1, (entries.size() + perPage() - 1) / perPage());
    }

    public void render() {
        FileConfiguration config = plugin.getConfig();
        Messages messages = plugin.messages();

        inventory.clear();
        slotEntries.clear();
        page = Math.max(0, Math.min(page, pages() - 1));

        TagResolver info = TagResolver.resolver(
                Placeholder.unparsed("page", String.valueOf(page + 1)),
                Placeholder.unparsed("pages", String.valueOf(pages())),
                Placeholder.unparsed("count", String.valueOf(entries.size())));

        if (entries.isEmpty()) {
            ConfigurationSection empty = config.getConfigurationSection("menu.empty");
            if (empty != null && empty.getBoolean("enabled", true)) {
                int slot = Math.max(0, Math.min(perPage() - 1, empty.getInt("slot", 22)));
                inventory.setItem(slot, ItemUtil.button(empty, messages, info));
            }
        } else {
            int start = page * perPage();
            for (int i = 0; i < perPage() && start + i < entries.size(); i++) {
                MailEntry entry = entries.get(start + i);
                inventory.setItem(i, displayItem(entry));
                slotEntries.put(i, entry);
            }
        }

        ConfigurationSection filler = config.getConfigurationSection("menu.filler");
        if (filler != null && filler.getBoolean("enabled", true)) {
            ItemStack fill = ItemUtil.button(filler, messages);
            for (int i = 0; i < 9; i++) {
                inventory.setItem(perPage() + i, fill);
            }
        }
        if (page > 0) {
            placeButton("previous", info);
        }
        if (page < pages() - 1) {
            placeButton("next", info);
        }
        if (!entries.isEmpty()) {
            placeButton("claim-all", info);
        }
        placeButton("close", info);
    }

    private ItemStack displayItem(MailEntry entry) {
        ItemStack item = entry.item().clone();
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        FileConfiguration config = plugin.getConfig();
        Messages messages = plugin.messages();

        String date;
        try {
            date = DateTimeFormatter.ofPattern(config.getString("menu.date-format", "dd/MM/yyyy HH:mm"))
                    .withZone(ZoneId.systemDefault())
                    .format(entry.createdAt());
        } catch (Exception e) {
            date = entry.createdAt().toString();
        }
        String noReason = messages.raw("no-reason", "Aucune");
        TagResolver resolver = TagResolver.resolver(
                Placeholder.unparsed("sender", entry.sender() == null ? messages.raw("console-name", "Serveur") : entry.sender()),
                Placeholder.unparsed("reason", entry.reason() == null || entry.reason().isBlank() ? noReason : entry.reason()),
                Placeholder.unparsed("date", date));

        List<Component> lore = new ArrayList<>();
        List<Component> existing = meta.lore();
        if (existing != null) {
            lore.addAll(existing);
        }
        for (String line : config.getStringList("menu.item-lore")) {
            lore.add(messages.parseItem(line, resolver));
        }
        meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private void placeButton(String key, TagResolver resolver) {
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("menu.buttons." + key);
        if (section != null) {
            inventory.setItem(buttonSlot(section), ItemUtil.button(section, plugin.messages(), resolver));
        }
    }

    private int buttonSlot(ConfigurationSection section) {
        return perPage() + Math.max(0, Math.min(8, section.getInt("slot", 0)));
    }

    private boolean isButton(String key, int slot) {
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("menu.buttons." + key);
        return section != null && buttonSlot(section) == slot;
    }

    public void handleClick(int slot) {
        if (slot < 0 || slot >= inventory.getSize()) {
            return;
        }
        MailEntry entry = slotEntries.get(slot);
        if (entry != null) {
            service.claim(player, this, entry);
            return;
        }
        if (page > 0 && isButton("previous", slot)) {
            page--;
            render();
            service.playSound(player, "page");
        } else if (page < pages() - 1 && isButton("next", slot)) {
            page++;
            render();
            service.playSound(player, "page");
        } else if (!entries.isEmpty() && isButton("claim-all", slot)) {
            service.claimAll(player, this);
        } else if (isButton("close", slot)) {
            player.closeInventory();
        }
    }
}
