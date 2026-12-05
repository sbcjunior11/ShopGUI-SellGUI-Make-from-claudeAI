package com.lifestealshop.service;

import com.lifestealshop.config.ShopConfig;
import com.lifestealshop.economy.EconomyHook;
import com.lifestealshop.model.ShopItem;
import com.lifestealshop.util.Money;
import com.lifestealshop.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.*;

/**
 * All money/item movement lives here. Everything runs on the main thread, so each method is atomic
 * with respect to other players. Every method re-validates from scratch - nothing is trusted from the GUI.
 */
public final class TransactionService {

    /** Hard ceiling on a single purchase (a full inventory of one stackable item). */
    private static final int MAX_QUANTITY = 36 * 64;

    public record SaleResult(Map<ShopItem, Integer> sold, int itemCount, double total, boolean failed) {
        public boolean isEmpty() { return itemCount == 0; }
    }

    private final JavaPlugin plugin;
    private final ShopConfig cfg;
    private final EconomyHook eco;

    public TransactionService(JavaPlugin plugin, ShopConfig cfg, EconomyHook eco) {
        this.plugin = plugin;
        this.cfg = cfg;
        this.eco = eco;
    }

    // ---------------------------------------------------------------- access

    public boolean hasAccess(Player p, ShopItem item) {
        for (String perm : item.permissions()) if (!p.hasPermission(perm)) return false;
        return true;
    }

    private boolean fail(Player p, String key, Object... pairs) {
        cfg.send(p, key, pairs);
        cfg.sound(p, false);
        return false;
    }

    // ---------------------------------------------------------------- buy

    public boolean buy(Player p, ShopItem item, int qty) {
        if (!eco.isAvailable()) return fail(p, "economy-unavailable");
        if (qty < 1 || qty > MAX_QUANTITY || (item.isCommand() && qty != 1)) return fail(p, "transaction-failed");
        if (!item.canBuy()) return fail(p, "not-for-sale", "item", item.name());
        if (!hasAccess(p, item)) return fail(p, "item-locked", "item", item.name());

        if (item.purchaseLimit() > 0 && purchased(p, item) + qty > item.purchaseLimit()) {
            return fail(p, "limit-reached", "item", item.name(), "limit", item.purchaseLimit());
        }
        long wait = cooldownRemaining(p, item);
        if (wait > 0) return fail(p, "cooldown", "item", item.name(), "time", Text.duration(wait));

        double total = Money.multiply(item.buyPrice(), qty);
        if (!eco.has(p, total)) {
            return fail(p, "not-enough-money", "price", cfg.money(total), "balance", cfg.money(eco.balance(p)));
        }

        // Check room BEFORE taking any money so a full inventory never costs the player anything.
        if (!item.isCommand() && capacity(p, item.template()) < qty) {
            return fail(p, "inventory-full", "amount", qty, "item", item.name());
        }

        if (!eco.withdraw(p, total)) return fail(p, "transaction-failed");

        if (item.isCommand()) {
            if (!runCommands(p, item)) {
                eco.deposit(p, total); // nothing was delivered - refund
                return fail(p, "transaction-failed");
            }
        } else {
            int leftover = give(p, item, qty);
            if (leftover > 0) { // should be impossible after the capacity check; refund defensively
                eco.deposit(p, Money.multiply(item.buyPrice(), leftover));
                plugin.getLogger().warning("Inventory overflow for " + p.getName() + " buying " + item.uid()
                        + "; refunded " + leftover + " item(s).");
                qty -= leftover;
                total = Money.multiply(item.buyPrice(), qty);
                if (qty <= 0) return fail(p, "inventory-full", "amount", leftover, "item", item.name());
            }
        }

        recordPurchase(p, item, qty);
        cfg.send(p, "bought", "amount", qty, "item", item.name(), "price", cfg.money(total));
        cfg.sound(p, true);
        return true;
    }

    private boolean runCommands(Player p, ShopItem item) {
        int ran = 0;
        for (String raw : item.commands()) {
            String cmd = raw.replace("{player}", p.getName()).replace("{uuid}", p.getUniqueId().toString());
            boolean ok;
            try {
                ok = Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
            } catch (Exception ex) {
                plugin.getLogger().severe("Command for " + item.uid() + " threw: " + ex.getMessage());
                ok = false;
            }
            if (!ok) {
                plugin.getLogger().severe("Command '" + cmd + "' for item " + item.uid() + " failed"
                        + (ran > 0 ? " after " + ran + " command(s) already ran - the purchase is NOT refunded." : "."));
                return ran > 0;
            }
            ran++;
        }
        return ran > 0;
    }

    private int capacity(Player p, ItemStack template) {
        int max = Math.max(1, template.getMaxStackSize());
        int room = 0;
        for (ItemStack s : p.getInventory().getStorageContents()) {
            if (s == null || s.getType().isAir()) room += max;
            else if (s.isSimilar(template)) room += Math.max(0, max - s.getAmount());
        }
        return room;
    }

    /** Returns the amount that did NOT fit. */
    private int give(Player p, ShopItem item, int qty) {
        int max = Math.max(1, item.template().getMaxStackSize());
        List<ItemStack> stacks = new ArrayList<>();
        for (int left = qty; left > 0; left -= max) stacks.add(item.newStack(Math.min(max, left)));
        Map<Integer, ItemStack> overflow = p.getInventory().addItem(stacks.toArray(new ItemStack[0]));
        int leftover = 0;
        for (ItemStack s : overflow.values()) leftover += s.getAmount();
        return leftover;
    }

    // ---------------------------------------------------------------- sell (single item type)

    /** @param all when true, qty is ignored and everything the player owns of that item is sold. */
    public boolean sell(Player p, ShopItem item, int qty, boolean all) {
        if (!eco.isAvailable()) return fail(p, "economy-unavailable");
        if (!item.canSell()) return fail(p, "cannot-sell", "item", item.name());
        if (!hasAccess(p, item)) return fail(p, "item-locked", "item", item.name());

        int have = count(p, item, 0);
        if (have <= 0) return fail(p, "nothing-to-sell", "item", item.name());
        int amount = all ? have : qty;
        if (amount < 1 || amount > MAX_QUANTITY * 4) return fail(p, "transaction-failed");
        if (have < amount) return fail(p, "not-enough-items", "item", item.name(), "have", have);

        double total = Money.multiply(item.sellPrice(), amount);
        if (!eco.deposit(p, total)) return fail(p, "transaction-failed"); // nothing removed yet

        int removed = remove(p, item.template(), amount);
        if (removed != amount) {
            plugin.getLogger().severe("Sell mismatch for " + p.getName() + " on " + item.uid()
                    + ": expected " + amount + ", removed " + removed);
        }
        cfg.send(p, "sold", "amount", amount, "item", item.name(), "price", cfg.money(total));
        cfg.sound(p, true);
        return true;
    }

    /** Counts matching items in storage slots starting at fromSlot (0 = include hotbar). */
    public int count(Player p, ShopItem item, int fromSlot) {
        ItemStack[] contents = p.getInventory().getStorageContents();
        int n = 0;
        for (int i = fromSlot; i < contents.length; i++) {
            ItemStack s = contents[i];
            if (s != null && item.template().isSimilar(s)) n += s.getAmount();
        }
        return n;
    }

    private int remove(Player p, ItemStack template, int qty) {
        PlayerInventory inv = p.getInventory();
        ItemStack[] contents = inv.getStorageContents();
        int left = qty;
        for (int i = 0; i < contents.length && left > 0; i++) {
            ItemStack s = contents[i];
            if (s == null || !template.isSimilar(s)) continue;
            int take = Math.min(left, s.getAmount());
            if (take == s.getAmount()) contents[i] = null;
            else s.setAmount(s.getAmount() - take);
            left -= take;
        }
        inv.setStorageContents(contents);
        return qty - left;
    }

    // ---------------------------------------------------------------- sell from a container (sell all / sell menu)

    /**
     * Sells every sellable stack in inv[from, to). With commit=false nothing is changed (used for estimates).
     * Money is deposited BEFORE items are removed, so a failed deposit never costs the player anything.
     */
    public SaleResult sellFrom(Player p, Inventory inv, int from, int to, boolean commit) {
        Map<ShopItem, Integer> sold = new LinkedHashMap<>();
        List<Integer> slots = new ArrayList<>();
        double total = 0;
        int count = 0;

        for (int i = from; i < to; i++) {
            ItemStack s = inv.getItem(i);
            if (s == null || s.getType().isAir()) continue;
            ShopItem match = findSellable(p, s);
            if (match == null) continue;
            sold.merge(match, s.getAmount(), Integer::sum);
            count += s.getAmount();
            total += Money.multiply(match.sellPrice(), s.getAmount());
            slots.add(i);
        }
        total = Money.round(total);

        if (count == 0 || !commit) return new SaleResult(sold, count, total, false);
        if (!eco.isAvailable() || !eco.deposit(p, total)) return new SaleResult(Map.of(), 0, 0, true);

        for (int slot : slots) inv.setItem(slot, null);
        return new SaleResult(sold, count, total, false);
    }

    /** /shop sellall */
    public void sellAll(Player p) {
        if (!eco.isAvailable()) { fail(p, "economy-unavailable"); return; }
        int from = cfg.sellAllIncludeHotbar() ? 0 : 9;
        SaleResult result = sellFrom(p, p.getInventory(), from, 36, true);
        if (result.failed()) fail(p, "transaction-failed");
        else if (result.isEmpty()) fail(p, "sellall-empty");
        else announceSale(p, result);
    }

    public void announceSale(Player p, SaleResult r) {
        cfg.send(p, "sellall-result", "count", r.itemCount(), "price", cfg.money(r.total()));
        int shown = 0;
        for (Map.Entry<ShopItem, Integer> e : r.sold().entrySet()) {
            if (shown++ >= 8) { cfg.sendRaw(p, "sellall-more", "more", r.sold().size() - 8); break; }
            cfg.sendRaw(p, "sellall-line", "amount", e.getValue(), "item", e.getKey().name(),
                    "price", cfg.money(Money.multiply(e.getKey().sellPrice(), e.getValue())));
        }
        cfg.sound(p, true);
    }

    /** Only PLAIN items that exactly match the configured template are sellable (no renamed/enchanted/damaged items). */
    private ShopItem findSellable(Player p, ItemStack stack) {
        for (ShopItem candidate : cfg.sellCandidates(stack.getType())) {
            if (candidate.template().isSimilar(stack) && hasAccess(p, candidate)) return candidate;
        }
        return null;
    }

    // ---------------------------------------------------------------- limits / cooldowns (persisted on the player)

    private NamespacedKey key(String prefix, ShopItem item) {
        return new NamespacedKey(plugin, prefix + item.uid());
    }

    public int purchased(Player p, ShopItem item) {
        return p.getPersistentDataContainer().getOrDefault(key("bought_", item), PersistentDataType.INTEGER, 0);
    }

    /** Seconds until the player may buy this item again (0 = now). */
    public long cooldownRemaining(Player p, ShopItem item) {
        if (item.cooldownSeconds() <= 0) return 0;
        long last = p.getPersistentDataContainer().getOrDefault(key("last_", item), PersistentDataType.LONG, 0L);
        if (last <= 0) return 0;
        long remainingMs = item.cooldownSeconds() * 1000L - (System.currentTimeMillis() - last);
        return remainingMs <= 0 ? 0 : (remainingMs + 999) / 1000;
    }

    private void recordPurchase(Player p, ShopItem item, int qty) {
        PersistentDataContainer pdc = p.getPersistentDataContainer();
        if (item.purchaseLimit() > 0) {
            NamespacedKey k = key("bought_", item);
            pdc.set(k, PersistentDataType.INTEGER, pdc.getOrDefault(k, PersistentDataType.INTEGER, 0) + qty);
        }
        if (item.cooldownSeconds() > 0) {
            pdc.set(key("last_", item), PersistentDataType.LONG, System.currentTimeMillis());
        }
    }
}
