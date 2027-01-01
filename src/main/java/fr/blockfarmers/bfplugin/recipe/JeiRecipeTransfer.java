package fr.blockfarmers.bfplugin.recipe;

import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.messaging.Messenger;
import org.bukkit.plugin.messaging.PluginMessageListener;

import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.logging.Level;

/**
 * Bouton « + » de JEI : remplit la grille de craft avec les objets du joueur.
 * <p>
 * JEI n'active ce bouton que si le serveur écoute ses canaux. Le client indique seulement quels
 * emplacements utiliser : tout est recalculé ici sur une copie de l'inventaire, puis appliqué d'un coup.
 * Si quelque chose ne va pas, rien n'est modifié : aucun objet ne peut être dupliqué ou perdu.
 */
public final class JeiRecipeTransfer implements PluginMessageListener {

    /** Canal que JEI cherche pour savoir si le serveur le prend en charge. Son contenu (triche) est ignoré. */
    private static final String PRESENCE = "jei:delete_player_item";
    private static final String TRANSFER = "jei:recipe_transfer";
    private static final String TRANSFER_COUNTED = "jei:recipe_transfer_counted";
    private static final String TRANSFER_WITH_RESULT = "jei:recipe_transfer_with_result";
    private static final String TRANSFER_COUNTED_WITH_RESULT = "jei:recipe_transfer_counted_with_result";
    private static final String RESULT = "jei:recipe_transfer_result";

    private static final int MAX_ENTRIES = 64;
    private static final int MAX_STACK = 99;

    private final Plugin plugin;

    public JeiRecipeTransfer(Plugin plugin) {
        this.plugin = plugin;
    }

    public void register() {
        Messenger messenger = plugin.getServer().getMessenger();
        for (String channel : List.of(PRESENCE, TRANSFER, TRANSFER_COUNTED, TRANSFER_WITH_RESULT, TRANSFER_COUNTED_WITH_RESULT)) {
            messenger.registerIncomingPluginChannel(plugin, channel, this);
        }
        messenger.registerOutgoingPluginChannel(plugin, RESULT);
    }

    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] message) {
        boolean counted = channel.equals(TRANSFER_COUNTED) || channel.equals(TRANSFER_COUNTED_WITH_RESULT);
        boolean withResult = channel.equals(TRANSFER_WITH_RESULT) || channel.equals(TRANSFER_COUNTED_WITH_RESULT);
        if (!counted && !withResult && !channel.equals(TRANSFER)) {
            return;
        }

        Request request;
        try {
            request = Request.read(ByteBuffer.wrap(message), counted, withResult);
        } catch (IllegalArgumentException | BufferUnderflowException e) {
            return; // message invalide ou falsifié
        }

        boolean done = false;
        try {
            done = transfer(player, request);
        } catch (RuntimeException e) {
            plugin.getLogger().log(Level.WARNING, "Transfert de recette JEI impossible pour " + player.getName(), e);
        }
        if (withResult) {
            player.sendPluginMessage(plugin, RESULT, resultMessage(request.id(), done));
        }
    }

    private boolean transfer(Player player, Request request) {
        if (player.isDead() || player.getGameMode() == GameMode.SPECTATOR || request.operations().isEmpty()) {
            return false;
        }
        InventoryView view = player.getOpenInventory();
        Layout layout = Layout.of(view);
        if (layout == null) {
            return false;
        }

        // Copie de travail : la grille est vidée en premier, puis l'inventaire
        Map<Integer, ItemStack> grid = copy(view, layout.gridFirst(), layout.gridLast());
        Map<Integer, ItemStack> storage = copy(view, layout.storageFirst(), layout.storageLast());

        // Ce que demande une fabrication : emplacement de la grille -> objet et quantité
        Map<Integer, Need> needs = new LinkedHashMap<>();
        for (Operation operation : request.operations()) {
            int target = operation.target();
            if (target < layout.gridFirst() || target > layout.gridLast()) {
                return false;
            }
            ItemStack source = grid.containsKey(operation.source()) ? grid.get(operation.source()) : storage.get(operation.source());
            if (source == null) {
                return false; // emplacement vide, ou interdit (résultat, armure, main secondaire)
            }
            Need need = needs.get(target);
            if (need == null) {
                needs.put(target, new Need(source.asOne(), operation.count(), operation.source()));
            } else if (need.item().isSimilar(source)) {
                needs.put(target, new Need(need.item(), need.count() + operation.count(), need.source()));
            } else {
                return false;
            }
        }

        int limit = request.max() ? MAX_STACK : 1;
        for (Need need : needs.values()) {
            limit = Math.min(limit, need.item().getMaxStackSize() / need.count());
        }
        int sets = 0;
        while (sets < limit && takeOneSet(needs.values(), grid, storage)) {
            sets++;
        }
        if (sets == 0) {
            return false;
        }

        // Ce qui restait dans la grille retourne dans l'inventaire ; s'il n'y a pas la place, on annule tout
        for (ItemStack leftover : grid.values()) {
            if (leftover != null && !store(leftover, storage)) {
                return false;
            }
        }

        storage.forEach((slot, item) -> setIfChanged(view, slot, item));
        for (int slot = layout.gridFirst(); slot <= layout.gridLast(); slot++) {
            Need need = needs.get(slot);
            setIfChanged(view, slot, need == null ? null : need.item().asQuantity(need.count() * sets));
        }
        player.updateInventory();
        return true;
    }

    /** Retire les objets d'une fabrication complète, ou ne retire rien s'il en manque. */
    private static boolean takeOneSet(Iterable<Need> needs, Map<Integer, ItemStack> grid, Map<Integer, ItemStack> storage) {
        Map<Integer, ItemStack> gridBefore = snapshot(grid);
        Map<Integer, ItemStack> storageBefore = snapshot(storage);
        for (Need need : needs) {
            int missing = need.count();
            missing = takeFrom(grid.containsKey(need.source()) ? grid : storage, need.source(), need.item(), missing);
            for (Map<Integer, ItemStack> slots : List.of(grid, storage)) {
                for (Integer slot : slots.keySet()) {
                    missing = takeFrom(slots, slot, need.item(), missing);
                }
            }
            if (missing > 0) {
                grid.putAll(gridBefore);
                storage.putAll(storageBefore);
                return false;
            }
        }
        return true;
    }

    private static int takeFrom(Map<Integer, ItemStack> slots, int slot, ItemStack wanted, int missing) {
        ItemStack item = slots.get(slot);
        if (missing <= 0 || item == null || !item.isSimilar(wanted)) {
            return missing;
        }
        int taken = Math.min(missing, item.getAmount());
        slots.put(slot, item.getAmount() == taken ? null : item.asQuantity(item.getAmount() - taken));
        return missing - taken;
    }

    private static boolean store(ItemStack item, Map<Integer, ItemStack> storage) {
        int left = item.getAmount();
        int maxStack = item.getMaxStackSize();
        for (Map.Entry<Integer, ItemStack> entry : storage.entrySet()) {
            ItemStack present = entry.getValue();
            if (left > 0 && present != null && present.getAmount() < maxStack && present.isSimilar(item)) {
                int added = Math.min(left, maxStack - present.getAmount());
                entry.setValue(present.asQuantity(present.getAmount() + added));
                left -= added;
            }
        }
        for (Map.Entry<Integer, ItemStack> entry : storage.entrySet()) {
            if (left > 0 && entry.getValue() == null) {
                int added = Math.min(left, maxStack);
                entry.setValue(item.asQuantity(added));
                left -= added;
            }
        }
        return left == 0;
    }

    private static Map<Integer, ItemStack> copy(InventoryView view, int first, int last) {
        Map<Integer, ItemStack> slots = new TreeMap<>();
        for (int slot = first; slot <= last; slot++) {
            ItemStack item = view.getItem(slot);
            slots.put(slot, item == null || item.isEmpty() ? null : item.clone());
        }
        return slots;
    }

    /** Les objets ne sont jamais modifiés sur place : copier la table suffit. */
    private static Map<Integer, ItemStack> snapshot(Map<Integer, ItemStack> slots) {
        return new TreeMap<>(slots);
    }

    private static void setIfChanged(InventoryView view, int slot, ItemStack item) {
        ItemStack present = view.getItem(slot);
        boolean empty = present == null || present.isEmpty();
        if (item == null ? !empty : (empty || !present.equals(item))) {
            view.setItem(slot, item);
        }
    }

    private static byte[] resultMessage(int id, boolean done) {
        ByteBuffer out = ByteBuffer.allocate(6);
        int value = id;
        while ((value & ~0x7F) != 0) {
            out.put((byte) (value & 0x7F | 0x80));
            value >>>= 7;
        }
        out.put((byte) value).put((byte) (done ? 1 : 0));
        byte[] bytes = new byte[out.position()];
        out.flip().get(bytes);
        return bytes;
    }

    private record Need(ItemStack item, int count, int source) {
    }

    private record Operation(int source, int target, int count) {
    }

    /** Emplacements utilisables. Les menus d'autres plugins qui imitent une table de craft sont refusés. */
    private record Layout(int gridFirst, int gridLast, int storageFirst, int storageLast) {

        static Layout of(InventoryView view) {
            if (!(view.getTopInventory() instanceof CraftingInventory crafting)) {
                return null;
            }
            int size = crafting.getMatrix().length;
            if (view.getType() == InventoryType.WORKBENCH && size == 9) {
                return new Layout(1, 9, 10, 45);
            }
            if (view.getType() == InventoryType.CRAFTING && size == 4) {
                return new Layout(1, 4, 9, 44);
            }
            return null;
        }
    }

    private record Request(List<Operation> operations, boolean max, int id) {

        static Request read(ByteBuffer in, boolean counted, boolean withResult) {
            List<Operation> operations = new ArrayList<>();
            int size = readSize(in);
            for (int i = 0; i < size; i++) {
                int source = readVarInt(in);
                int target = readVarInt(in);
                int count = counted ? readVarInt(in) : 1;
                if (count < 1 || count > MAX_STACK) {
                    throw new IllegalArgumentException("quantité");
                }
                operations.add(new Operation(source, target, count));
            }
            // Listes des emplacements de la grille et de l'inventaire : inutiles, le serveur les connaît déjà
            for (int list = 0; list < 2; list++) {
                int slots = readSize(in);
                for (int i = 0; i < slots; i++) {
                    readVarInt(in);
                }
            }
            boolean max = in.get() != 0;
            in.get(); // fabrications complètes uniquement : c'est toujours le cas ici
            return new Request(operations, max, withResult ? readVarInt(in) : 0);
        }

        private static int readSize(ByteBuffer in) {
            int size = readVarInt(in);
            if (size < 0 || size > MAX_ENTRIES) {
                throw new IllegalArgumentException("taille");
            }
            return size;
        }

        private static int readVarInt(ByteBuffer in) {
            int value = 0;
            for (int shift = 0; shift < 35; shift += 7) {
                byte part = in.get();
                value |= (part & 0x7F) << shift;
                if ((part & 0x80) == 0) {
                    return value;
                }
            }
            throw new IllegalArgumentException("varint");
        }
    }
}
