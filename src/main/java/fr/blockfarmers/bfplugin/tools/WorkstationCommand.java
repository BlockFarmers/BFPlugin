package fr.blockfarmers.bfplugin.tools;

import fr.blockfarmers.bfplugin.BFPlugin;
import fr.blockfarmers.bfplugin.util.Messages;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.List;

public final class WorkstationCommand implements TabExecutor {

    public enum Type {
        GRINDSTONE("bfplugin.grindstone"),
        STONECUTTER("bfplugin.stonecutter");

        private final String permission;

        Type(String permission) {
            this.permission = permission;
        }
    }

    private final Type type;
    private final Messages messages;

    public WorkstationCommand(BFPlugin plugin, Type type) {
        this.type = type;
        this.messages = plugin.messages();
    }

    @Override
    @SuppressWarnings({"deprecation", "removal"})
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            messages.send(sender, "player-only");
            return true;
        }
        if (!player.hasPermission(type.permission)) {
            messages.send(player, "no-permission");
            return true;
        }
        switch (type) {
            case GRINDSTONE -> player.openGrindstone(null, true);
            case STONECUTTER -> player.openStonecutter(null, true);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String alias, @NotNull String[] args) {
        return List.of();
    }
}
