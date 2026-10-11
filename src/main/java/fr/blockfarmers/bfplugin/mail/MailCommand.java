package fr.blockfarmers.bfplugin.mail;

import fr.blockfarmers.bfplugin.BFPlugin;
import fr.blockfarmers.bfplugin.util.Messages;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public final class MailCommand implements TabExecutor {

    private static final String PERM_USE = "bfplugin.mail";
    private static final String PERM_ADMIN = "bfplugin.mail.admin";

    private final BFPlugin plugin;
    private final MailService service;
    private final Messages messages;

    public MailCommand(BFPlugin plugin, MailService service) {
        this.plugin = plugin;
        this.service = service;
        this.messages = plugin.messages();
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (args.length == 0) {
            if (!(sender instanceof Player player)) {
                messages.send(sender, "usage-admin");
                return true;
            }
            if (!player.hasPermission(PERM_USE)) {
                messages.send(player, "no-permission");
                return true;
            }
            service.openMenu(player);
            return true;
        }

        if (!sender.hasPermission(PERM_ADMIN)) {
            messages.send(sender, "no-permission");
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "send" -> handleSend(sender, args);
            case "give" -> handleGive(sender, args);
            case "template" -> handleTemplate(sender, args);
            case "reload" -> {
                plugin.reloadPlugin();
                messages.send(sender, "reloaded");
            }
            default -> messages.send(sender, "usage-admin");
        }
        return true;
    }

    private void handleSend(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            messages.send(sender, "player-only");
            return;
        }
        if (args.length < 2) {
            messages.send(sender, "usage-send");
            return;
        }
        OfflinePlayer target = resolveTarget(sender, args[1]);
        if (target == null) {
            return;
        }
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) {
            messages.send(sender, "hand-empty");
            return;
        }
        Integer amount = args.length >= 3 ? parseAmount(sender, args[2]) : Integer.valueOf(hand.getAmount());
        if (amount == null) {
            return;
        }
        ItemStack model = hand.clone();
        model.setAmount(1);
        service.send(sender, target, displayName(target, args[1]), model, amount, joinFrom(args, 3));
    }

    private void handleGive(CommandSender sender, String[] args) {
        if (args.length < 3) {
            messages.send(sender, "usage-give");
            return;
        }
        OfflinePlayer target = resolveTarget(sender, args[1]);
        if (target == null) {
            return;
        }
        ItemStack model = service.resolveItem(args[2]);
        if (model == null) {
            messages.send(sender, "unknown-item", Placeholder.unparsed("item", args[2]));
            return;
        }
        Integer amount = args.length >= 4 ? parseAmount(sender, args[3]) : Integer.valueOf(model.getAmount());
        if (amount == null) {
            return;
        }
        model.setAmount(1);
        service.send(sender, target, displayName(target, args[1]), model, amount, joinFrom(args, 4));
    }

    private void handleTemplate(CommandSender sender, String[] args) {
        if (args.length < 2) {
            messages.send(sender, "usage-template");
            return;
        }
        switch (args[1].toLowerCase(Locale.ROOT)) {
            case "save" -> {
                if (!(sender instanceof Player player)) {
                    messages.send(sender, "player-only");
                    return;
                }
                if (args.length < 3) {
                    messages.send(sender, "usage-template");
                    return;
                }
                String name = args[2].toLowerCase(Locale.ROOT);
                if (!name.matches("[a-z0-9_-]{1,64}")) {
                    messages.send(sender, "template-invalid-name");
                    return;
                }
                ItemStack hand = player.getInventory().getItemInMainHand();
                if (hand.getType().isAir()) {
                    messages.send(sender, "hand-empty");
                    return;
                }
                service.saveTemplate(sender, name, hand.clone());
            }
            case "delete" -> {
                if (args.length < 3) {
                    messages.send(sender, "usage-template");
                    return;
                }
                service.deleteTemplate(sender, args[2].toLowerCase(Locale.ROOT));
            }
            case "list" -> {
                List<String> names = service.templateNames();
                if (names.isEmpty()) {
                    messages.send(sender, "template-list-empty");
                } else {
                    messages.send(sender, "template-list", Placeholder.unparsed("templates", String.join(", ", names)));
                }
            }
            default -> messages.send(sender, "usage-template");
        }
    }

    private OfflinePlayer resolveTarget(CommandSender sender, String name) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) {
            return online;
        }
        OfflinePlayer offline = Bukkit.getOfflinePlayerIfCached(name);
        if (offline != null && (offline.hasPlayedBefore() || offline.isOnline())) {
            return offline;
        }
        messages.send(sender, "player-not-found", Placeholder.unparsed("player", name));
        return null;
    }

    private String displayName(OfflinePlayer player, String fallback) {
        return player.getName() != null ? player.getName() : fallback;
    }

    private Integer parseAmount(CommandSender sender, String input) {
        int max = Math.max(1, plugin.getConfig().getInt("mail.max-amount", 2304));
        try {
            int amount = Integer.parseInt(input);
            if (amount >= 1 && amount <= max) {
                return amount;
            }
        } catch (NumberFormatException ignored) {
        }
        messages.send(sender, "invalid-amount", Placeholder.unparsed("max", String.valueOf(max)));
        return null;
    }

    private String joinFrom(String[] args, int start) {
        if (args.length <= start) {
            return null;
        }
        return String.join(" ", Arrays.copyOfRange(args, start, args.length));
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String alias, @NotNull String[] args) {
        if (!sender.hasPermission(PERM_ADMIN) || args.length == 0) {
            return List.of();
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        List<String> options = new ArrayList<>();

        if (args.length == 1) {
            options.addAll(List.of("send", "give", "template", "reload"));
        } else if (args.length == 2 && (sub.equals("send") || sub.equals("give"))) {
            Bukkit.getOnlinePlayers().forEach(p -> options.add(p.getName()));
        } else if (args.length == 2 && sub.equals("template")) {
            options.addAll(List.of("save", "delete", "list"));
        } else if (args.length == 3 && sub.equals("give")) {
            options.addAll(service.templateNames());
            String prefix = args[2].toLowerCase(Locale.ROOT);
            if (!prefix.isEmpty()) {
                Arrays.stream(Material.values())
                        .filter(m -> !m.name().startsWith("LEGACY_") && m.isItem() && !m.isAir())
                        .map(m -> m.name().toLowerCase(Locale.ROOT))
                        .filter(n -> n.startsWith(prefix))
                        .limit(50)
                        .forEach(options::add);
            }
        } else if (args.length == 3 && sub.equals("template") && args[1].equalsIgnoreCase("delete")) {
            options.addAll(service.templateNames());
        } else if ((args.length == 3 && sub.equals("send")) || (args.length == 4 && sub.equals("give"))) {
            options.addAll(List.of("1", "16", "32", "64"));
        }

        String current = args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.stream().filter(o -> o.toLowerCase(Locale.ROOT).startsWith(current)).toList();
    }
}
