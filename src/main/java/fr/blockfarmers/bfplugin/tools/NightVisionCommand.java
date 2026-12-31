package fr.blockfarmers.bfplugin.tools;

import fr.blockfarmers.bfplugin.BFPlugin;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * /nv : active ou désactive une vision nocturne sans limite de durée.
 * Le choix est enregistré sur le joueur : il survit à la mort, au lait et à la reconnexion.
 */
public final class NightVisionCommand implements TabExecutor, Listener {

    private static final String PERMISSION = "bfplugin.nightvision";

    private final BFPlugin plugin;
    private final NamespacedKey enabledKey;

    public NightVisionCommand(BFPlugin plugin) {
        this.plugin = plugin;
        this.enabledKey = new NamespacedKey(plugin, "nightvision");
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            plugin.messages().send(sender, "player-only");
            return true;
        }
        // Un joueur qui a perdu la permission doit quand même pouvoir couper l'effet
        if (isEnabled(player)) {
            disable(player);
            plugin.messages().send(player, "nightvision-off");
            return true;
        }
        if (!player.hasPermission(PERMISSION)) {
            plugin.messages().send(player, "no-permission");
            return true;
        }
        player.getPersistentDataContainer().set(enabledKey, PersistentDataType.BYTE, (byte) 1);
        apply(player);
        plugin.messages().send(player, "nightvision-on");
        return true;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String alias, @NotNull String[] args) {
        return List.of();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        refresh(event.getPlayer());
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        refreshNextTick(event.getPlayer());
    }

    /** Le lait et le totem retirent tous les effets : on remet celui-ci juste après. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEffectRemoved(EntityPotionEffectEvent event) {
        if (!(event.getEntity() instanceof Player player) || event.getNewEffect() != null
                || !event.getModifiedType().equals(PotionEffectType.NIGHT_VISION)) {
            return;
        }
        if (event.getCause() == EntityPotionEffectEvent.Cause.MILK
                || event.getCause() == EntityPotionEffectEvent.Cause.TOTEM) {
            refreshNextTick(player);
        }
    }

    private void refreshNextTick(Player player) {
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                refresh(player);
            }
        });
    }

    private void refresh(Player player) {
        if (!isEnabled(player)) {
            return;
        }
        if (player.hasPermission(PERMISSION)) {
            apply(player);
        } else {
            disable(player);
        }
    }

    private boolean isEnabled(Player player) {
        return player.getPersistentDataContainer().has(enabledKey, PersistentDataType.BYTE);
    }

    private void apply(Player player) {
        // Sans particules, avec l'icône pour rappeler que l'effet est actif
        player.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION,
                PotionEffect.INFINITE_DURATION, 0, false, false, true));
    }

    private void disable(Player player) {
        player.getPersistentDataContainer().remove(enabledKey);
        PotionEffect current = player.getPotionEffect(PotionEffectType.NIGHT_VISION);
        // Une potion classique (durée limitée) n'est pas retirée
        if (current != null && current.isInfinite()) {
            player.removePotionEffect(PotionEffectType.NIGHT_VISION);
        }
    }
}
