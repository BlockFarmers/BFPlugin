package fr.blockfarmers.bfplugin;

import fr.blockfarmers.bfplugin.database.Database;
import fr.blockfarmers.bfplugin.mail.MailCommand;
import fr.blockfarmers.bfplugin.mail.MailListener;
import fr.blockfarmers.bfplugin.mail.MailRepository;
import fr.blockfarmers.bfplugin.mail.MailService;
import fr.blockfarmers.bfplugin.recipe.JeiRecipeTransfer;
import fr.blockfarmers.bfplugin.tools.CondenseCommand;
import fr.blockfarmers.bfplugin.tools.FurnaceCommand;
import fr.blockfarmers.bfplugin.tools.NightVisionCommand;
import fr.blockfarmers.bfplugin.tools.WorkstationCommand;
import fr.blockfarmers.bfplugin.util.Messages;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabExecutor;
import org.bukkit.plugin.java.JavaPlugin;

import org.bukkit.configuration.ConfigurationSection;

import java.io.File;
import java.util.Map;
import java.util.logging.Level;

public final class BFPlugin extends JavaPlugin {

    private static final int CONFIG_VERSION = 4;

    private Database database;
    private Messages messages;
    private MailService mailService;
    private FurnaceCommand furnaceCommand;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        updateConfig();
        messages = new Messages(this);

        // Commandes utilitaires : indépendantes de la base de données
        furnaceCommand = new FurnaceCommand(this);
        register("furnace", furnaceCommand);
        register("condense", new CondenseCommand(this));
        register("grindstone", new WorkstationCommand(this, WorkstationCommand.Type.GRINDSTONE));
        register("stonecutter", new WorkstationCommand(this, WorkstationCommand.Type.STONECUTTER));
        NightVisionCommand nightVisionCommand = new NightVisionCommand(this);
        register("nv", nightVisionCommand);
        getServer().getPluginManager().registerEvents(nightVisionCommand, this);
        new JeiRecipeTransfer(this).register();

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

    private void register(String name, TabExecutor executor) {
        PluginCommand command = getCommand(name);
        if (command != null) {
            command.setExecutor(executor);
            command.setTabCompleter(executor);
        }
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
        if (furnaceCommand != null) {
            furnaceCommand.clearCache();
        }
    }

    private void updateConfig() {
        int current = getConfig().getInt("config-version", 1);
        if (current >= CONFIG_VERSION) {
            return;
        }

        // Depuis la v2 : on garde toutes les valeurs déjà personnalisées et on ajoute les nouvelles sections.
        // Depuis la v1 (format incompatible) : seuls les identifiants de base de données sont conservés.
        boolean keepAll = current >= 2;
        ConfigurationSection oldValues = keepAll ? getConfig() : getConfig().getConfigurationSection("database");
        Map<String, Object> savedValues = oldValues != null ? oldValues.getValues(true) : Map.of();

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
        for (Map.Entry<String, Object> entry : savedValues.entrySet()) {
            if (entry.getValue() instanceof ConfigurationSection || entry.getKey().equals("config-version")) {
                continue;
            }
            getConfig().set(keepAll ? entry.getKey() : "database." + entry.getKey(), entry.getValue());
        }
        saveConfig();
        getLogger().warning("config.yml mis à jour (v" + current + " -> v" + CONFIG_VERSION + "). "
                + "Ancienne version sauvegardée dans " + backup.getName() + ", "
                + (keepAll ? "réglages existants conservés." : "identifiants de base de données conservés."));
    }

    public Messages messages() {
        return messages;
    }
}
