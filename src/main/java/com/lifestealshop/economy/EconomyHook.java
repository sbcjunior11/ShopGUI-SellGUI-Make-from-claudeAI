package com.lifestealshop.economy;

import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.RegisteredServiceProvider;

/** Thin Vault wrapper. Resolves the provider lazily so load order never matters. */
public final class EconomyHook {

    private Economy economy;

    public boolean hook() {
        RegisteredServiceProvider<Economy> rsp = Bukkit.getServicesManager().getRegistration(Economy.class);
        economy = rsp == null ? null : rsp.getProvider();
        return economy != null;
    }

    public boolean isAvailable() {
        return economy != null || hook();
    }

    public double balance(OfflinePlayer player) {
        return isAvailable() ? economy.getBalance(player) : 0D;
    }

    public boolean has(OfflinePlayer player, double amount) {
        return isAvailable() && economy.has(player, amount);
    }

    public boolean withdraw(OfflinePlayer player, double amount) {
        if (!isAvailable() || amount <= 0) return false;
        EconomyResponse r = economy.withdrawPlayer(player, amount);
        return r != null && r.transactionSuccess();
    }

    public boolean deposit(OfflinePlayer player, double amount) {
        if (!isAvailable() || amount <= 0) return false;
        EconomyResponse r = economy.depositPlayer(player, amount);
        return r != null && r.transactionSuccess();
    }
}
