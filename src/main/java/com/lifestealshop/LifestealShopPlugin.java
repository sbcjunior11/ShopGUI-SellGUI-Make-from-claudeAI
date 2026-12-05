package com.lifestealshop;

import com.lifestealshop.command.ShopCommand;
import com.lifestealshop.config.ShopConfig;
import com.lifestealshop.economy.EconomyHook;
import com.lifestealshop.gui.MenuFactory;
import com.lifestealshop.gui.MenuListener;
import com.lifestealshop.service.TransactionService;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.logging.Level;

public final class LifestealShopPlugin extends JavaPlugin {

    private ShopConfig shopConfig;
    private EconomyHook economy;
    private MenuFactory menus;

    @Override
    public void onEnable() {
        economy = new EconomyHook();
        shopConfig = new ShopConfig(this);
        try {
            shopConfig.reload();
        } catch (Exception ex) {
            getLogger().log(Level.SEVERE, "Could not load configuration - disabling.", ex);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        TransactionService transactions = new TransactionService(this, shopConfig, economy);
        menus = new MenuFactory(shopConfig, transactions, economy);
        getServer().getPluginManager().registerEvents(new MenuListener(this, shopConfig, transactions, menus), this);

        PluginCommand command = getCommand("shop");
        if (command != null) {
            ShopCommand handler = new ShopCommand(this, shopConfig, economy, transactions, menus);
            command.setExecutor(handler);
            command.setTabCompleter(handler);
        }

        // Economy plugins may register after us; check again once every plugin is enabled.
        getServer().getScheduler().runTask(this, () -> {
            if (economy.hook()) getLogger().info("Hooked into Vault economy.");
            else getLogger().severe("No Vault economy provider found! Install an economy plugin (e.g. EssentialsX).");
        });

        getLogger().info("Loaded " + shopConfig.categories().size() + " categories / " + shopConfig.itemCount() + " items.");
    }

    @Override
    public void onDisable() {
        if (menus != null) menus.closeAllMenus(); // returns items held in open sell menus
    }

    /** Closes open menus first so nobody trades against stale prices, then reloads both config files. */
    public void reloadAll() {
        menus.closeAllMenus();
        shopConfig.reload();
    }
}
