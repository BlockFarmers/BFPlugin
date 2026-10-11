package fr.blockfarmers.bfplugin.mail;

import fr.blockfarmers.bfplugin.BFPlugin;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;

import java.util.UUID;

public final class MailListener implements Listener {

    private final BFPlugin plugin;
    private final MailService service;

    public MailListener(BFPlugin plugin, MailService service) {
        this.plugin = plugin;
        this.service = service;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder(false) instanceof MailMenu menu)) {
            return;
        }
        event.setCancelled(true);
        if (event.getClickedInventory() != top || !(event.getWhoClicked() instanceof Player)) {
            return;
        }
        menu.handleClick(event.getRawSlot());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder(false) instanceof MailMenu) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (!plugin.getConfig().getBoolean("mail.notify-on-join", true)) {
            return;
        }
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        long delay = Math.max(0, plugin.getConfig().getLong("mail.join-notify-delay", 60));

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            service.countMails(uuid, count -> {
                if (count > 0 && player.isOnline()) {
                    plugin.messages().send(player, "join-notify", Placeholder.unparsed("count", String.valueOf(count)));
                }
            });
        }, delay);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        service.onQuit(event.getPlayer().getUniqueId());
    }
}
