package fr.blockfarmers.bfplugin;

import fr.blockfarmers.bfplugin.database.Database;
import fr.blockfarmers.bfplugin.mail.MailCommand;
import fr.blockfarmers.bfplugin.mail.MailListener;
import fr.blockfarmers.bfplugin.mail.MailRepository;
import fr.blockfarmers.bfplugin.mail.MailService;
import fr.blockfarmers.bfplugin.util.Messages;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

import org.bukkit.configuration.ConfigurationSection;

import java.io.File;
import java.util.Map;
import java.util.logging.Level;

public final class BFPlugin extends JavaPlugin {

    private static final int CONFIG_VERSION = 2;

    private Database database;
    private Messages messages;
    private MailService mailService;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        updateConfig();
        messages = new Messages(this);

        try {
            database = new Database(this);
            database.connect();
        } catch (Exception e) {
            getLogger().log(Level.SEVERE, "Impossible de se connecter à la base de données. Vérifie la section 'database' du config.yml.", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        MailRepository repository = new MailRepository(database, getLogger());
        try {
            repository.createTables();
        } catch (Exception e) {
            getLogger().log(Level.SEVERE, "Impossible de créer les tables.", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        mailService = new MailService(this, repository);
        mailService.loadTemplates();

        PluginCommand command = getCommand("mail");
        PluginCommand adminCommand = getCommand("bfplugin");
        if (adminCommand != null) {
            BFCommand adminExecutor = new BFCommand(this);
            adminCommand.setExecutor(adminExecutor);
            adminCommand.setTabCompleter(adminExecutor);
        }

        if (command != null) {
            MailCommand executor = new MailCommand(this, mailService);
            command.setExecutor(executor);
            command.setTabCompleter(executor);
        }
        getServer().getPluginManager().registerEvents(new MailListener(this, mailService), this);

        getLogger().info("BFPlugin activé.");
    }

    @Override
    public void onDisable() {
        if (mailService != null) {
            mailService.closeAllMenus();
        }
        if (database != null) {
            database.close();
        }
    }

    public void reloadPlugin() {
        reloadConfig();
        updateConfig();
        if (mailService != null) {
            mailService.loadTemplates();
        }
    }

    private void updateConfig() {
        int current = getConfig().getInt("config-version", 1);
        if (current >= CONFIG_VERSION) {
            return;
        }

        ConfigurationSection oldDatabase = getConfig().getConfigurationSection("database");
        Map<String, Object> databaseValues = oldDatabase != null ? oldDatabase.getValues(true) : Map.of();

        File file = new File(getDataFolder(), "config.yml");
        File backup = new File(getDataFolder(), "config-ancien-v" + current + ".yml");
        if (backup.exists() && !backup.delete()) {
            getLogger().warning("Impossible de supprimer l'ancienne sauvegarde " + backup.getName());
        }
        if (!file.renameTo(backup)) {
            getLogger().warning("Impossible de sauvegarder l'ancien config.yml, mise à jour annulée.");
            return;
        }

        saveDefaultConfig();
        reloadConfig();
        for (Map.Entry<String, Object> entry : databaseValues.entrySet()) {
            if (!(entry.getValue() instanceof ConfigurationSection)) {
                getConfig().set("database." + entry.getKey(), entry.getValue());
            }
        }
        saveConfig();
        getLogger().warning("config.yml mis à jour (v" + current + " -> v" + CONFIG_VERSION + "). "
                + "Ancienne version sauvegardée dans " + backup.getName() + ", identifiants de base de données conservés.");
    }

    public Messages messages() {
        return messages;
    }
}
