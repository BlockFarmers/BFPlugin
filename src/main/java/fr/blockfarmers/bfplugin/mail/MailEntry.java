package fr.blockfarmers.bfplugin.mail;

import org.bukkit.inventory.ItemStack;

import java.time.Instant;
import java.util.UUID;

public record MailEntry(long id, UUID playerUuid, ItemStack item, String sender, String reason, Instant createdAt) {
}
