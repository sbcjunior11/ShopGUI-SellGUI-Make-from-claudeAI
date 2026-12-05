package com.lifestealshop.gui;

import com.lifestealshop.config.ShopConfig;
import com.lifestealshop.model.ShopCategory;
import com.lifestealshop.model.ShopItem;
import com.lifestealshop.service.TransactionService;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Routes clicks inside shop menus. Static menus cancel EVERY interaction (clicks, shift-clicks, number keys,
 * double-click collect, drags, creative clone) so nothing can ever be taken out of them.
 * The sell menu is the only one that lets items in, and it protects its control row explicitly.
 */
public final class MenuListener implements Listener {

    private static final String PERM_SELL = "lifestealshop.sell";
    private static final String PERM_SELLALL = "lifestealshop.sellall";

    private final JavaPlugin plugin;
    private final ShopConfig cfg;
    private final TransactionService tx;
    private final MenuFactory menus;
    private final Map<UUID, Long> lastAction = new HashMap<>();

    public MenuListener(JavaPlugin plugin, ShopConfig cfg, TransactionService tx, MenuFactory menus) {
        this.plugin = plugin;
        this.cfg = cfg;
        this.tx = tx;
        this.menus = menus;
    }

    // ================================================================ clicks

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (!(top.getHolder() instanceof MenuHolder holder)) return;
        if (!(e.getWhoClicked() instanceof Player p)) return;

        boolean alreadyCancelled = e.isCancelled();

        if (holder instanceof MenuHolder.Sell) {
            if (!alreadyCancelled) handleSellClick(e, p, top);
            return;
        }

        e.setCancelled(true); // static menu: nothing may move, ever
        if (alreadyCancelled || e.getClickedInventory() != top) return;

        int slot = e.getRawSlot();
        ClickType click = e.getClick();

        if (holder instanceof MenuHolder.Main main) handleMain(p, main, slot);
        else if (holder instanceof MenuHolder.Category cat) handleCategory(p, cat, slot, click);
        else if (holder instanceof MenuHolder.Confirm confirm) handleConfirm(p, confirm, slot);
    }

    private void handleMain(Player p, MenuHolder.Main holder, int slot) {
        ShopCategory category = holder.categories().get(slot);
        if (category != null) {
            if (!menus.canOpen(p, category)) { cfg.send(p, "category-locked"); cfg.sound(p, false); return; }
            cfg.clickSound(p);
            menus.openCategory(p, category, 0);
            return;
        }
        switch (slot) {
            case Layout.MAIN_CLOSE -> p.closeInventory();
            case Layout.MAIN_SELL -> {
                if (!p.hasPermission(PERM_SELL)) { cfg.send(p, "no-permission"); return; }
                cfg.clickSound(p);
                menus.openSell(p);
            }
            case Layout.MAIN_SELLALL -> {
                if (!p.hasPermission(PERM_SELLALL)) { cfg.send(p, "no-permission"); return; }
                if (throttled(p)) return;
                tx.sellAll(p);
                menus.refresh(p);
            }
            default -> { }
        }
    }

    private void handleCategory(Player p, MenuHolder.Category holder, int slot, ClickType click) {
        ShopItem item = holder.items().get(slot);
        if (item != null) { handleItemClick(p, holder, item, click); return; }

        switch (slot) {
            case Layout.CAT_BACK -> { cfg.clickSound(p); menus.openMain(p); }
            case Layout.CAT_CLOSE -> p.closeInventory();
            case Layout.CAT_PREV -> { holder.setPage(holder.page() - 1); cfg.clickSound(p); menus.refresh(p); }
            case Layout.CAT_NEXT -> { holder.setPage(holder.page() + 1); cfg.clickSound(p); menus.refresh(p); }
            default -> { }
        }
    }

    private void handleItemClick(Player p, MenuHolder.Category holder, ShopItem item, ClickType click) {
        switch (click) {
            case LEFT -> {
                if (throttled(p)) return;
                tx.buy(p, item, 1);
                menus.refresh(p);
            }
            case RIGHT -> {
                if (throttled(p)) return;
                tx.sell(p, item, 1, false);
                menus.refresh(p);
            }
            case SHIFT_LEFT -> {
                if (!item.supportsQuickBuy() || throttled(p)) return;
                if (cfg.confirmQuick()) {
                    cfg.clickSound(p);
                    menus.openConfirm(p, MenuHolder.Mode.BUY, item, item.quickAmount(), holder.category(), holder.page());
                } else {
                    tx.buy(p, item, item.quickAmount());
                    menus.refresh(p);
                }
            }
            case SHIFT_RIGHT -> {
                if (!item.canSell() || throttled(p)) return;
                if (cfg.confirmQuick()) {
                    cfg.clickSound(p);
                    menus.openConfirm(p, MenuHolder.Mode.SELL, item, 0, holder.category(), holder.page());
                } else {
                    tx.sell(p, item, 0, true);
                    menus.refresh(p);
                }
            }
            default -> { }
        }
    }

    private void handleConfirm(Player p, MenuHolder.Confirm holder, int slot) {
        if (slot == Layout.CONFIRM_YES) {
            if (throttled(p)) return;
            if (holder.mode() == MenuHolder.Mode.BUY) tx.buy(p, holder.item(), holder.quantity());
            else tx.sell(p, holder.item(), holder.quantity(), holder.quantity() <= 0);
            returnTo(p, holder);
        } else if (slot == Layout.CONFIRM_NO) {
            cfg.clickSound(p);
            returnTo(p, holder);
        }
    }

    private void returnTo(Player p, MenuHolder.Confirm holder) {
        if (holder.back() != null) menus.openCategory(p, holder.back(), holder.backPage());
        else p.closeInventory();
    }

    // ================================================================ sell menu

    private void handleSellClick(InventoryClickEvent e, Player p, Inventory top) {
        InventoryAction action = e.getAction();

        // Double-click "collect to cursor" could pull the decorative panes out of the control row.
        if (action == InventoryAction.COLLECT_TO_CURSOR) { e.setCancelled(true); return; }

        Inventory clicked = e.getClickedInventory();
        if (clicked == null) return;

        if (clicked == top) {
            int raw = e.getRawSlot();
            if (raw >= Layout.SELL_SLOTS) { // control row: never movable
                e.setCancelled(true);
                switch (raw) {
                    case Layout.SELL_BUTTON -> {
                        if (!p.hasPermission(PERM_SELL)) { cfg.send(p, "no-permission"); return; }
                        if (throttled(p)) return;
                        performSell(p, top);
                    }
                    case Layout.SELL_BACK -> later(() -> menus.openMain(p));
                    case Layout.SELL_CLOSE -> later(p::closeInventory);
                    default -> { }
                }
                return;
            }
            scheduleRefresh(p, top); // normal item movement in the drop zone
            return;
        }

        // Click in the player's own inventory
        if (action == InventoryAction.MOVE_TO_OTHER_INVENTORY) {
            // Vanilla shift-click could land items in the control row. Do the move ourselves.
            e.setCancelled(true);
            ItemStack current = e.getCurrentItem();
            if (current == null || current.getType().isAir()) return;
            ItemStack remainder = moveIntoDropZone(top, current.clone());
            clicked.setItem(e.getSlot(), remainder.getAmount() <= 0 ? null : remainder);
        }
        scheduleRefresh(p, top);
    }

    /** Merges into matching stacks first, then empty slots - never touching the control row. */
    private ItemStack moveIntoDropZone(Inventory top, ItemStack stack) {
        int max = Math.max(1, stack.getMaxStackSize());
        for (int i = 0; i < Layout.SELL_SLOTS && stack.getAmount() > 0; i++) {
            ItemStack cur = top.getItem(i);
            if (cur != null && cur.isSimilar(stack) && cur.getAmount() < max) {
                int move = Math.min(max - cur.getAmount(), stack.getAmount());
                cur.setAmount(cur.getAmount() + move);
                top.setItem(i, cur);
                stack.setAmount(stack.getAmount() - move);
            }
        }
        for (int i = 0; i < Layout.SELL_SLOTS && stack.getAmount() > 0; i++) {
            ItemStack cur = top.getItem(i);
            if (cur == null || cur.getType().isAir()) {
                int move = Math.min(max, stack.getAmount());
                ItemStack put = stack.clone();
                put.setAmount(move);
                top.setItem(i, put);
                stack.setAmount(stack.getAmount() - move);
            }
        }
        return stack;
    }

    private void performSell(Player p, Inventory top) {
        TransactionService.SaleResult result = tx.sellFrom(p, top, 0, Layout.SELL_SLOTS, true);
        if (result.failed()) { cfg.send(p, "transaction-failed"); cfg.sound(p, false); }
        else if (result.isEmpty()) { cfg.send(p, "sell-menu-empty"); cfg.sound(p, false); }
        else tx.announceSale(p, result);
        menus.refreshSell(p, top);
    }

    // ================================================================ drag / close / quit

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (!(top.getHolder() instanceof MenuHolder holder)) return;

        if (holder instanceof MenuHolder.Sell) {
            for (int raw : e.getRawSlots()) {
                if (raw >= Layout.SELL_SLOTS && raw < top.getSize()) { e.setCancelled(true); return; }
            }
            if (e.getWhoClicked() instanceof Player p) scheduleRefresh(p, top);
            return;
        }
        e.setCancelled(true);
    }

    /** Anything left in the sell menu goes back to the player - closing, disconnecting, reloading or shutdown. */
    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder() instanceof MenuHolder.Sell)) return;
        if (!(e.getPlayer() instanceof Player p)) return;
        Inventory inv = e.getInventory();
        for (int i = 0; i < Layout.SELL_SLOTS; i++) {
            ItemStack stack = inv.getItem(i);
            if (stack == null || stack.getType().isAir()) continue;
            inv.setItem(i, null); // clear first so it can never be returned twice
            p.getInventory().addItem(stack).values()
                    .forEach(left -> p.getWorld().dropItemNaturally(p.getLocation(), left));
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        lastAction.remove(e.getPlayer().getUniqueId());
    }

    // ================================================================ helpers

    /** Small per-player rate limit on transactions so macro/auto-click spam cannot lag the server. */
    private boolean throttled(Player p) {
        long now = System.currentTimeMillis();
        Long last = lastAction.put(p.getUniqueId(), now);
        return last != null && now - last < cfg.clickCooldownMs();
    }

    private void later(Runnable task) {
        Bukkit.getScheduler().runTask(plugin, task);
    }

    private void scheduleRefresh(Player p, Inventory top) {
        later(() -> {
            if (p.isOnline() && p.getOpenInventory().getTopInventory() == top) menus.refreshSell(p, top);
        });
    }
}
