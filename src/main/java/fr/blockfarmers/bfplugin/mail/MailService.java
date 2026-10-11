package fr.blockfarmers.bfplugin.mail;

import fr.blockfarmers.bfplugin.BFPlugin;
import fr.blockfarmers.bfplugin.util.ItemUtil;
import fr.blockfarmers.bfplugin.util.Messages;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.logging.Level;

public final class MailService {

    @FunctionalInterface
    public interface DbTask<T> {
        T run() throws Exception;
    }

    private final BFPlugin plugin;
    private final MailRepository repository;
    private final Messages messages;

    private final Set<UUID> busy = ConcurrentHashMap.newKeySet();
    private final Map<String, ItemStack> templates = new ConcurrentHashMap<>();

    public MailService(BFPlugin plugin, MailRepository repository) {
        this.plugin = plugin;
        this.repository = repository;
        this.messages = plugin.messages();
    }

    public <T> void async(DbTask<T> task, Consumer<T> onSuccess, Consumer<Exception> onError) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                T result = task.run();
                sync(() -> {
                    if (onSuccess != null) {
                        onSuccess.accept(result);
                    }
                });
            } catch (Exception e) {
                plugin.getLogger().log(Level.SEVERE, "Erreur de base de données", e);
                if (onError != null) {
                    sync(() -> onError.accept(e));
                }
            }
        });
    }

    private void sync(Runnable runnable) {
        if (plugin.isEnabled()) {
            Bukkit.getScheduler().runTask(plugin, runnable);
        }
    }

    public void openMenu(Player player) {
        MailMenu menu = new MailMenu(plugin, this, player);
        async(() -> repository.fetch(player.getUniqueId()), entries -> {
            if (!player.isOnline()) {
                return;
            }
            menu.setEntries(entries);
            player.openInventory(menu.getInventory());
            playSound(player, "open");
        }, e -> messages.send(player, "database-error"));
    }

    public void reloadMenu(MailMenu menu) {
        Player player = menu.getPlayer();
        async(() -> repository.fetch(player.getUniqueId()), entries -> {
            if (player.isOnline() && menu.isOpenFor(player)) {
                menu.setEntries(entries);
            }
        }, null);
    }

    public void closeAllMenus() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getOpenInventory().getTopInventory().getHolder(false) instanceof MailMenu) {
                player.closeInventory();
            }
        }
    }

    /**
     * @param model
     * @param amount
     */
    public void send(CommandSender sender, OfflinePlayer target, String targetName, ItemStack model, int amount, String reason) {
        List<ItemStack> stacks = ItemUtil.split(model, amount);
        String senderName = senderName(sender);
        UUID uuid = target.getUniqueId();

        TagResolver resolver = TagResolver.resolver(
                Placeholder.unparsed("player", targetName),
                Placeholder.unparsed("sender", senderName),
                Placeholder.unparsed("amount", String.valueOf(amount)),
                Placeholder.component("item", ItemUtil.name(model)));

        Player online = target.getPlayer();
        if (online != null && plugin.getConfig().getBoolean("mail.direct-give-if-space", true)
                && ItemUtil.fitsAll(online.getInventory(), stacks)) {
            online.getInventory().addItem(stacks.toArray(new ItemStack[0]));
            messages.send(sender, "sent-direct", resolver);
            if (online != sender) {
                messages.send(online, "received-direct", resolver);
            }
            return;
        }

        List<MailRepository.PendingItem> pending = new ArrayList<>();
        for (ItemStack stack : stacks) {
            pending.add(new MailRepository.PendingItem(stack.serializeAsBytes(), senderName, reason));
        }

        async(() -> {
            repository.insert(uuid, pending);
            return null;
        }, ignored -> {
            messages.send(sender, "sent", resolver);
            Player receiver = Bukkit.getPlayer(uuid);
            if (receiver != null) {
                if (plugin.getConfig().getBoolean("mail.notify-on-receive", true)) {
                    messages.send(receiver, "received", resolver);
                }
                if (receiver.getOpenInventory().getTopInventory().getHolder(false) instanceof MailMenu menu) {
                    reloadMenu(menu);
                }
            }
        }, e -> messages.send(sender, "database-error"));
    }

    public void claim(Player player, MailMenu menu, MailEntry entry) {
        UUID uuid = player.getUniqueId();
        if (!busy.add(uuid)) {
            return;
        }
        if (!ItemUtil.fitsAll(player.getInventory(), List.of(entry.item()))) {
            busy.remove(uuid);
            messages.send(player, "inventory-full");
            playSound(player, "error");
            return;
        }

        async(() -> repository.delete(entry.id(), uuid), deleted -> {
            busy.remove(uuid);
            if (!deleted) {
                messages.send(player, "already-claimed");
                reloadMenu(menu);
                return;
            }
            giveOrReturn(player, List.of(entry));
            messages.send(player, "claimed",
                    Placeholder.unparsed("amount", String.valueOf(entry.item().getAmount())),
                    Placeholder.component("item", ItemUtil.name(entry.item())));
            playSound(player, "claim");
            reloadMenu(menu);
        }, e -> {
            busy.remove(uuid);
            messages.send(player, "database-error");
        });
    }

    public void claimAll(Player player, MailMenu menu) {
        UUID uuid = player.getUniqueId();
        if (!busy.add(uuid)) {
            return;
        }
        List<MailEntry> entries = menu.getEntries();
        if (entries.isEmpty()) {
            busy.remove(uuid);
            messages.send(player, "mail-empty");
            return;
        }

        ItemStack[] simulation = ItemUtil.copyStorage(player.getInventory());
        List<MailEntry> selected = new ArrayList<>();
        for (MailEntry entry : entries) {
            if (ItemUtil.simulateAdd(simulation, entry.item())) {
                selected.add(entry);
            }
        }
        if (selected.isEmpty()) {
            busy.remove(uuid);
            messages.send(player, "inventory-full");
            playSound(player, "error");
            return;
        }

        List<Long> ids = selected.stream().map(MailEntry::id).toList();
        async(() -> repository.deleteMany(ids, uuid), deletedIds -> {
            busy.remove(uuid);
            List<MailEntry> claimed = selected.stream().filter(e -> deletedIds.contains(e.id())).toList();
            giveOrReturn(player, claimed);
            messages.send(player, "claimed-all",
                    Placeholder.unparsed("claimed", String.valueOf(claimed.size())),
                    Placeholder.unparsed("remaining", String.valueOf(Math.max(0, entries.size() - claimed.size()))));
            playSound(player, "claim");
            reloadMenu(menu);
        }, e -> {
            busy.remove(uuid);
            messages.send(player, "database-error");
        });
    }

    private void giveOrReturn(Player player, List<MailEntry> entries) {
        UUID uuid = player.getUniqueId();
        List<MailRepository.PendingItem> toReturn = new ArrayList<>();

        for (MailEntry entry : entries) {
            if (!player.isOnline()) {
                toReturn.add(new MailRepository.PendingItem(entry.item().serializeAsBytes(), entry.sender(), entry.reason()));
                continue;
            }
            Map<Integer, ItemStack> leftovers = player.getInventory().addItem(entry.item().clone());
            for (ItemStack leftover : leftovers.values()) {
                toReturn.add(new MailRepository.PendingItem(leftover.serializeAsBytes(), entry.sender(), entry.reason()));
            }
        }

        if (toReturn.isEmpty()) {
            return;
        }
        async(() -> {
            repository.insert(uuid, toReturn);
            return null;
        }, ignored -> {
            if (player.isOnline()) {
                messages.send(player, "items-returned", Placeholder.unparsed("count", String.valueOf(toReturn.size())));
            }
        }, null);
    }

    public void countMails(UUID uuid, Consumer<Integer> callback) {
        async(() -> repository.count(uuid), callback, null);
    }

    public void onQuit(UUID uuid) {
        busy.remove(uuid);
    }

    public void loadTemplates() {
        async(repository::loadTemplates, loaded -> {
            templates.clear();
            templates.putAll(loaded);
            plugin.getLogger().info(loaded.size() + " modèle(s) d'objet chargé(s).");
        }, null);
    }

    public ItemStack resolveItem(String input) {
        ItemStack template = templates.get(input.toLowerCase(Locale.ROOT));
        if (template != null) {
            return template.clone();
        }
        Material material = Material.matchMaterial(input);
        if (material != null && material.isItem() && !material.isAir()) {
            return new ItemStack(material);
        }
        return null;
    }

    public List<String> templateNames() {
        return templates.keySet().stream().sorted().toList();
    }

    public void saveTemplate(CommandSender sender, String name, ItemStack item) {
        byte[] data = item.serializeAsBytes();
        String createdBy = senderName(sender);
        async(() -> {
            repository.saveTemplate(name, data, createdBy);
            return null;
        }, ignored -> {
            templates.put(name, item.clone());
            messages.send(sender, "template-saved", Placeholder.unparsed("name", name));
        }, e -> messages.send(sender, "database-error"));
    }

    public void deleteTemplate(CommandSender sender, String name) {
        async(() -> repository.deleteTemplate(name), deleted -> {
            if (deleted) {
                templates.remove(name);
                messages.send(sender, "template-deleted", Placeholder.unparsed("name", name));
            } else {
                messages.send(sender, "template-unknown", Placeholder.unparsed("name", name));
            }
        }, e -> messages.send(sender, "database-error"));
    }

    public String senderName(CommandSender sender) {
        return sender instanceof Player player ? player.getName() : messages.raw("console-name", "Serveur");
    }

    public void playSound(Player player, String key) {
        String sound = plugin.getConfig().getString("menu.sounds." + key, "");
        if (sound == null || sound.isBlank()) {
            return;
        }
        try {
            player.playSound(Sound.sound(Key.key(sound), Sound.Source.MASTER, 1f, 1f));
        } catch (Exception e) {
            plugin.getLogger().warning("Son invalide dans menu.sounds." + key + " : " + sound);
        }
    }
}
