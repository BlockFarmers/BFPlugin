package fr.blockfarmers.bfplugin.tools;

import fr.blockfarmers.bfplugin.BFPlugin;
import fr.blockfarmers.bfplugin.util.ItemUtil;
import fr.blockfarmers.bfplugin.util.Messages;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.block.ShulkerBox;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.FurnaceRecipe;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

public final class FurnaceCommand implements TabExecutor {

    private static final String PERM = "bfplugin.furnace";
    private static final Set<String> ALL_ARGS = Set.of("all", "tout", "inventaire", "inv");

    private final BFPlugin plugin;
    private final Messages messages;
    private List<FurnaceRecipe> recipes;

    public FurnaceCommand(BFPlugin plugin) {
        this.plugin = plugin;
        this.messages = plugin.messages();
    }

    public void clearCache() {
        recipes = null;
    }

    private List<FurnaceRecipe> recipes() {
        if (recipes == null) {
            List<FurnaceRecipe> list = new ArrayList<>();
            Iterator<Recipe> it = Bukkit.recipeIterator();
            while (it.hasNext()) {
                if (it.next() instanceof FurnaceRecipe furnace) {
                    list.add(furnace);
                }
            }
            recipes = list;
        }
        return recipes;
    }

    private FurnaceRecipe find(ItemStack item) {
        if (!ToolUtil.isPlain(item)) {
            return null;
        }
        for (FurnaceRecipe recipe : recipes()) {
            if (recipe.getInputChoice().test(item)) {
                return recipe;
            }
        }
        return null;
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
        boolean all = args.length > 0 && ALL_ARGS.contains(args[0].toLowerCase(Locale.ROOT));
        if (all) {
            smeltAll(player);
        } else {
            smeltHand(player);
        }
        return true;
    }

    private void smeltHand(Player player) {
        PlayerInventory inventory = player.getInventory();
        ItemStack hand = inventory.getItemInMainHand();
        if (hand.getItemMeta() instanceof BlockStateMeta meta && meta.getBlockState() instanceof ShulkerBox box) {
            smeltShulker(player, hand, meta, box);
            return;
        }
        if (hand.getType().isAir()) {
            messages.send(player, "hand-empty");
            return;
        }
        FurnaceRecipe recipe = find(hand);
        if (recipe == null) {
            messages.send(player, "furnace-not-smeltable", Placeholder.component("item", ItemUtil.name(hand)));
            return;
        }
        int inputAmount = hand.getAmount();
        ItemStack result = recipe.getResult();
        List<ItemStack> stacks = ItemUtil.split(result, result.getAmount() * inputAmount);

        inventory.setItemInMainHand(stacks.removeFirst());
        boolean dropped = ToolUtil.giveOrDrop(player, stacks);
        giveExperience(player, recipe.getExperience() * inputAmount);

        messages.send(player, "furnace-done",
                Placeholder.unparsed("amount", String.valueOf(result.getAmount() * inputAmount)),
                Placeholder.component("item", ItemUtil.name(result)));
        if (dropped) {
            messages.send(player, "items-dropped");
        }
    }

    /** Cuit le contenu de la shulker tenue en main : chaque pile reste dans son emplacement. */
    private void smeltShulker(Player player, ItemStack hand, BlockStateMeta meta, ShulkerBox box) {
        // Des shulkers empilées partagent le même contenu : une seule à la fois
        if (hand.getAmount() != 1) {
            messages.send(player, "furnace-shulker-stacked");
            return;
        }
        ItemStack[] contents = box.getInventory().getContents();
        Batch batch = smelt(contents);
        if (batch.smelted() == 0) {
            messages.send(player, "furnace-shulker-nothing");
            return;
        }
        box.getInventory().setContents(contents);
        meta.setBlockState(box);
        hand.setItemMeta(meta);
        player.getInventory().setItemInMainHand(hand);
        finish(player, batch, "furnace-shulker-done");
    }

    private void smeltAll(Player player) {
        PlayerInventory inventory = player.getInventory();
        ItemStack[] contents = inventory.getStorageContents();
        Batch batch = smelt(contents);
        if (batch.smelted() == 0) {
            messages.send(player, "furnace-nothing");
            return;
        }
        inventory.setStorageContents(contents);
        finish(player, batch, "furnace-all-done");
    }

    private record Batch(int smelted, float experience, List<ItemStack> overflow) {
    }

    /** Remplace dans le tableau chaque pile qui peut être cuite. */
    private Batch smelt(ItemStack[] contents) {
        List<ItemStack> overflow = new ArrayList<>();
        int smelted = 0;
        float experience = 0;
        for (int i = 0; i < contents.length; i++) {
            ItemStack item = contents[i];
            FurnaceRecipe recipe = find(item);
            if (recipe == null) {
                continue;
            }
            ItemStack result = recipe.getResult();
            List<ItemStack> stacks = ItemUtil.split(result, result.getAmount() * item.getAmount());
            smelted += item.getAmount();
            experience += recipe.getExperience() * item.getAmount();
            contents[i] = stacks.removeFirst();
            overflow.addAll(stacks);
        }
        return new Batch(smelted, experience, overflow);
    }

    private void finish(Player player, Batch batch, String message) {
        boolean dropped = ToolUtil.giveOrDrop(player, batch.overflow());
        giveExperience(player, batch.experience());
        messages.send(player, message, Placeholder.unparsed("amount", String.valueOf(batch.smelted())));
        if (dropped) {
            messages.send(player, "items-dropped");
        }
    }

    private void giveExperience(Player player, float amount) {
        if (!plugin.getConfig().getBoolean("furnace.give-experience", true) || amount <= 0) {
            return;
        }
        int points = (int) Math.floor(amount);
        if (ThreadLocalRandom.current().nextFloat() < amount - points) {
            points++;
        }
        if (points > 0) {
            player.giveExp(points, true);
        }
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String alias, @NotNull String[] args) {
        if (args.length == 1 && sender.hasPermission(PERM) && "all".startsWith(args[0].toLowerCase(Locale.ROOT))) {
            return List.of("all");
        }
        return List.of();
    }
}
