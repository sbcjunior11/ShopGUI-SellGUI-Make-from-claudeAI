package com.lifestealshop.model;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.util.List;

/**
 * One purchasable / sellable entry. A price of 0 means "not available" in that direction.
 * {@code template} is the plain item that is delivered to (and matched against) players.
 */
public record ShopItem(
        String uid,
        String id,
        String categoryId,
        Material material,
        ItemStack template,
        String name,
        List<String> description,
        double buyPrice,
        double sellPrice,
        List<String> permissions,
        boolean premium,
        boolean glow,
        int quickAmount,
        List<String> commands,
        int purchaseLimit,
        long cooldownSeconds,
        boolean heart) {

    public boolean canBuy() { return buyPrice > 0; }

    public boolean canSell() { return sellPrice > 0 && commands.isEmpty(); }

    public boolean isCommand() { return !commands.isEmpty(); }

    public boolean supportsQuickBuy() { return canBuy() && !isCommand() && quickAmount > 1; }

    public ItemStack newStack(int amount) {
        ItemStack stack = template.clone();
        stack.setAmount(amount);
        return stack;
    }

    @Override public boolean equals(Object o) { return o instanceof ShopItem other && uid.equals(other.uid); }

    @Override public int hashCode() { return uid.hashCode(); }
}
