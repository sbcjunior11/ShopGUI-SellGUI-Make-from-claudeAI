package com.lifestealshop.command;

import com.lifestealshop.LifestealShopPlugin;
import com.lifestealshop.config.ShopConfig;
import com.lifestealshop.economy.EconomyHook;
import com.lifestealshop.gui.MenuFactory;
import com.lifestealshop.model.ShopCategory;
import com.lifestealshop.service.TransactionService;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class ShopCommand implements TabExecutor {

    private final LifestealShopPlugin plugin;
    private final ShopConfig cfg;
    private final EconomyHook eco;
    private final TransactionService tx;
    private final MenuFactory menus;

    public ShopCommand(LifestealShopPlugin plugin, ShopConfig cfg, EconomyHook eco, TransactionService tx, MenuFactory menus) {
        this.plugin = plugin;
        this.cfg = cfg;
        this.eco = eco;
        this.tx = tx;
        this.menus = menus;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            openMain(sender);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "help" -> help(sender);
            case "reload" -> reload(sender);
            case "sell" -> {
                Player p = playerOnly(sender, "lifestealshop.sell");
                if (p == null) return true;
                if (!eco.isAvailable()) { cfg.send(p, "economy-unavailable"); return true; }
                menus.openSell(p);
            }
            case "sellall" -> {
                Player p = playerOnly(sender, "lifestealshop.sellall");
                if (p == null) return true;
                tx.sellAll(p);
            }
            default -> {
                ShopCategory category = cfg.findCategory(sub);
                if (category == null) {
                    cfg.send(sender, "unknown-subcommand");
                    help(sender);
                    return true;
                }
                Player p = playerOnly(sender, "lifestealshop.use");
                if (p == null) return true;
                if (!menus.canOpen(p, category)) { cfg.send(p, "category-locked"); return true; }
                if (!eco.isAvailable()) { cfg.send(p, "economy-unavailable"); return true; }
                menus.openCategory(p, category, 0);
            }
        }
        return true;
    }

    private void openMain(CommandSender sender) {
        Player p = playerOnly(sender, "lifestealshop.use");
        if (p == null) return;
        if (!eco.isAvailable()) { cfg.send(p, "economy-unavailable"); return; }
        menus.openMain(p);
    }

    /** Returns the player if the sender is a player with the permission; otherwise messages and returns null. */
    private Player playerOnly(CommandSender sender, String permission) {
        if (!(sender instanceof Player p)) { cfg.send(sender, "players-only"); return null; }
        if (!p.hasPermission(permission)) { cfg.send(p, "no-permission"); return null; }
        return p;
    }

    private void reload(CommandSender sender) {
        if (!sender.hasPermission("lifestealshop.admin")) { cfg.send(sender, "no-permission"); return; }
        try {
            plugin.reloadAll();
            cfg.send(sender, "reloaded", "categories", cfg.categories().size(), "items", cfg.itemCount());
        } catch (Exception ex) {
            plugin.getLogger().severe("Reload failed: " + ex);
            cfg.send(sender, "reload-failed", "error", String.valueOf(ex.getMessage()));
        }
    }

    private void help(CommandSender sender) {
        cfg.sendRaw(sender, "help-header");
        cfg.sendRaw(sender, "help-open");
        if (sender.hasPermission("lifestealshop.sell")) cfg.sendRaw(sender, "help-sell");
        if (sender.hasPermission("lifestealshop.sellall")) cfg.sendRaw(sender, "help-sellall");
        if (sender.hasPermission("lifestealshop.admin")) cfg.sendRaw(sender, "help-reload");
        cfg.sendRaw(sender, "help-help");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1) return List.of();
        String typed = args[0].toLowerCase(Locale.ROOT);

        List<String> options = new ArrayList<>();
        options.add("help");
        if (sender.hasPermission("lifestealshop.sell")) options.add("sell");
        if (sender.hasPermission("lifestealshop.sellall")) options.add("sellall");
        if (sender.hasPermission("lifestealshop.admin")) options.add("reload");
        if (sender instanceof Player p) {
            for (ShopCategory c : cfg.categories()) if (menus.canOpen(p, c)) options.add(c.id());
        }
        options.removeIf(o -> !o.startsWith(typed));
        return options;
    }
}
