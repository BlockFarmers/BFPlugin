package fr.blockfarmers.bfplugin.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

public final class Messages {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private final JavaPlugin plugin;

    public Messages(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public Component parse(String input, TagResolver... resolvers) {
        return MM.deserialize(input == null ? "" : input, resolvers);
    }

    public Component parseItem(String input, TagResolver... resolvers) {
        return parse(input, resolvers).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    public String raw(String key, String def) {
        return plugin.getConfig().getString("messages." + key, def);
    }

    public void send(CommandSender to, String key, TagResolver... resolvers) {
        String message = raw(key, null);
        if (message == null || message.isEmpty()) {
            return;
        }
        to.sendMessage(parse(raw("prefix", "") + message, resolvers));
    }
}
