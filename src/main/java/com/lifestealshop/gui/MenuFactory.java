package com.lifestealshop.gui;

import com.lifestealshop.config.ShopConfig;
import com.lifestealshop.economy.EconomyHook;
import com.lifestealshop.model.ShopCategory;
import com.lifestealshop.model.ShopItem;
import com.lifestealshop.service.TransactionService;
import com.lifestealshop.util.Money;
import com.lifestealshop.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds every shop screen. Layout: dark glass frame, emerald corner accents, gold for premium items.
 * Screens are re-populated in place after transactions so the player's cursor never jumps.
 */
public final class MenuFactory {

    private final ShopConfig cfg;
    private final TransactionService tx;
    private final EconomyHook eco;

    public MenuFactory(ShopConfig cfg, TransactionService tx, EconomyHook eco) {
        this.cfg = cfg;
        this.tx = tx;
        this.eco = eco;
    }

    private Inventory create(MenuHolder holder, int size, String title) {
        Inventory inv = Bukkit.createInventory(holder, size, Text.chat(title));
        holder.bind(inv);
        return inv;
    }

    // ================================================================ MAIN MENU

    public void openMain(Player p) {
        MenuHolder.Main holder = new MenuHolder.Main();
        Inventory inv = create(holder, 54, cfg.guiString("main-title", "&8» &#2ECC71&lLifesteal Shop"));
        populateMain(inv, holder, p);
        p.openInventory(inv);
    }

    private void populateMain(Inventory inv, MenuHolder.Main holder, Player p) {
        frame(inv);
        holder.categories().clear();

        ItemStack header = button("header", Material.PLAYER_HEAD, "player", p.getName(), "balance", cfg.money(eco.balance(p)));
        if (header.getItemMeta() instanceof SkullMeta skull) {
            skull.setOwningPlayer(p);
            header.setItemMeta(skull);
        }
        inv.setItem(Layout.HEADER, header);

        for (ShopCategory c : cfg.categories()) {
            inv.setItem(c.slot(), categoryIcon(p, c));
            holder.categories().put(c.slot(), c);
        }

        inv.setItem(Layout.MAIN_SELL, button("sell-menu", Material.HOPPER));
        inv.setItem(Layout.MAIN_CLOSE, button("close", Material.BARRIER));
        inv.setItem(Layout.MAIN_SELLALL, button("sell-all", Material.EMERALD));
    }

    private ItemStack categoryIcon(Player p, ShopCategory c) {
        String descColor = cfg.guiString("description-color", "&7");
        List<String> lore = new ArrayList<>();
        for (String d : c.description()) lore.add(descColor + d);
        lore.add("");
        lore.add(cfg.lore("category-items", "count", c.items().size()));
        lore.add("");
        lore.add(canOpen(p, c) ? cfg.lore("category-open") : cfg.lore("category-locked"));
        return icon(c.icon(), c.name(), lore, c.glow());
    }

    public boolean canOpen(Player p, ShopCategory c) {
        return c.permission() == null || c.permission().isBlank() || p.hasPermission(c.permission());
    }

    // ================================================================ CATEGORY MENU

    public void openCategory(Player p, ShopCategory category, int page) {
        MenuHolder.Category holder = new MenuHolder.Category(category, page);
        Inventory inv = create(holder, 54, category.title());
        populateCategory(inv, holder, p);
        p.openInventory(inv);
    }

    private void populateCategory(Inventory inv, MenuHolder.Category holder, Player p) {
        ShopCategory cat = holder.category();
        List<ShopItem> items = cat.items();
        int perPage = Layout.ITEM_SLOTS.length;
        int pages = Math.max(1, (items.size() + perPage - 1) / perPage);
        int page = Math.max(0, Math.min(holder.page(), pages - 1));
        holder.setPage(page);

        frame(inv);
        holder.items().clear();

        // Header: the category icon itself, with page info
        List<String> headLore = new ArrayList<>();
        String descColor = cfg.guiString("description-color", "&7");
        for (String d : cat.description()) headLore.add(descColor + d);
        headLore.add("");
        headLore.add(cfg.lore("page", "page", page + 1, "pages", pages));
        inv.setItem(Layout.HEADER, icon(cat.icon(), cat.name(), headLore, cat.glow()));

        for (int i = 0; i < perPage; i++) {
            int index = page * perPage + i;
            if (index >= items.size()) continue; // frame() already placed the filler
            int slot = Layout.ITEM_SLOTS[i];
            ShopItem item = items.get(index);
            inv.setItem(slot, shopItemIcon(p, item));
            holder.items().put(slot, item);
        }

        inv.setItem(Layout.CAT_BACK, button("back", Material.ARROW));
        inv.setItem(Layout.CAT_BALANCE, button("balance", Material.GOLD_INGOT, "balance", cfg.money(eco.balance(p))));
        inv.setItem(Layout.CAT_CLOSE, button("close", Material.BARRIER));
        if (page > 0) inv.setItem(Layout.CAT_PREV, button("prev-page", Material.SPECTRAL_ARROW, "page", page, "pages", pages));
        if (page < pages - 1) inv.setItem(Layout.CAT_NEXT, button("next-page", Material.SPECTRAL_ARROW, "page", page + 2, "pages", pages));
    }

    private ItemStack shopItemIcon(Player p, ShopItem it) {
        boolean locked = !tx.hasAccess(p, it);
        String format = it.premium()
                ? cfg.guiString("premium-name-format", "&#FFD700&l{name}")
                : cfg.guiString("item-name-format", "&#2ECC71&l{name}");
        String descColor = cfg.guiString("description-color", "&7");

        List<String> lore = new ArrayList<>();
        if (it.premium()) lore.add(cfg.lore("premium-tag"));
        for (String d : it.description()) lore.add(descColor + d);
        lore.add("");
        lore.add(it.canBuy() ? cfg.lore("buy-price", "price", cfg.money(it.buyPrice())) : cfg.lore("buy-unavailable"));
        lore.add(it.canSell() ? cfg.lore("sell-price", "price", cfg.money(it.sellPrice())) : cfg.lore("sell-unavailable"));
        if (it.canSell()) lore.add(cfg.lore("owned", "count", tx.count(p, it, 0)));
        if (it.purchaseLimit() > 0) lore.add(cfg.lore("limit", "used", tx.purchased(p, it), "limit", it.purchaseLimit()));
        if (it.cooldownSeconds() > 0) {
            long wait = tx.cooldownRemaining(p, it);
            lore.add(wait > 0 ? cfg.lore("cooldown-active", "time", Text.duration(wait))
                              : cfg.lore("cooldown", "time", Text.duration(it.cooldownSeconds())));
        }
        lore.add("");
        if (locked) {
            lore.add(cfg.lore("locked"));
        } else {
            if (it.canBuy()) {
                lore.add(cfg.lore("click-buy"));
                if (it.supportsQuickBuy()) lore.add(cfg.lore("click-buy-quick", "amount", it.quickAmount()));
            }
            if (it.canSell()) {
                lore.add(cfg.lore("click-sell"));
                lore.add(cfg.lore("click-sell-all"));
            }
        }

        ItemStack stack = it.newStack(1);
        decorate(stack, format.replace("{name}", it.name()), lore, it.glow());
        return stack;
    }

    // ================================================================ CONFIRM MENU

    /** @param qty quantity; 0 means "everything I own" when selling. */
    public void openConfirm(Player p, MenuHolder.Mode mode, ShopItem item, int qty, ShopCategory back, int backPage) {
        int amount = qty;
        if (mode == MenuHolder.Mode.SELL && qty <= 0) amount = tx.count(p, item, 0);
        if (amount <= 0) {
            cfg.send(p, "nothing-to-sell", "item", item.name());
            cfg.sound(p, false);
            return;
        }

        MenuHolder.Confirm holder = new MenuHolder.Confirm(mode, item, qty, back, backPage);
        Inventory inv = create(holder, 27, cfg.guiString("confirm-title", "&8» &#2ECC71&lConfirm"));
        frame(inv);

        double unit = mode == MenuHolder.Mode.BUY ? item.buyPrice() : item.sellPrice();
        boolean buying = mode == MenuHolder.Mode.BUY;
        List<String> lore = new ArrayList<>();
        lore.add(buying ? cfg.lore("confirm-action-buy") : cfg.lore("confirm-action-sell"));
        lore.add(cfg.lore("confirm-amount", "amount", amount));
        lore.add(cfg.lore("confirm-total", "price", cfg.money(Money.multiply(unit, amount))));
        lore.add(cfg.lore("confirm-balance", "balance", cfg.money(eco.balance(p))));

        ItemStack preview = item.newStack(Math.max(1, Math.min(amount, Math.max(1, item.template().getMaxStackSize()))));
        String format = item.premium()
                ? cfg.guiString("premium-name-format", "&#FFD700&l{name}")
                : cfg.guiString("item-name-format", "&#2ECC71&l{name}");
        decorate(preview, format.replace("{name}", item.name()), lore, item.glow());

        inv.setItem(Layout.CONFIRM_ITEM, preview);
        inv.setItem(Layout.CONFIRM_YES, button("confirm", Material.EMERALD_BLOCK));
        inv.setItem(Layout.CONFIRM_NO, button("cancel", Material.REDSTONE_BLOCK));
        p.openInventory(inv);
    }

    // ================================================================ SELL MENU

    public void openSell(Player p) {
        MenuHolder.Sell holder = new MenuHolder.Sell();
        Inventory inv = create(holder, 54, cfg.guiString("sell-title", "&8» &#2ECC71&lSell Items"));

        // Slots 0-44 stay empty on purpose: they are the drop zone. Only the control bar is decorated.
        ItemStack border = filler(cfg.border());
        for (int i = Layout.SELL_SLOTS; i < 54; i++) inv.setItem(i, border);
        inv.setItem(Layout.SELL_SLOTS + 1, filler(cfg.accent()));
        inv.setItem(Layout.SELL_SLOTS + 7, filler(cfg.accent()));
        inv.setItem(Layout.SELL_BACK, button("back", Material.ARROW));
        inv.setItem(Layout.SELL_CLOSE, button("close", Material.BARRIER));

        refreshSell(p, inv);
        p.openInventory(inv);
    }

    /** Updates the live payout estimate on the sell button. */
    public void refreshSell(Player p, Inventory inv) {
        TransactionService.SaleResult estimate = tx.sellFrom(p, inv, 0, Layout.SELL_SLOTS, false);
        inv.setItem(Layout.SELL_BUTTON, button("sell-confirm", Material.EMERALD_BLOCK,
                "count", estimate.itemCount(), "price", cfg.money(estimate.total())));
    }

    // ================================================================ refresh / close

    /** Re-draws the player's open Main/Category menu (balances, owned counts, limits). */
    public void refresh(Player p) {
        Inventory top = p.getOpenInventory().getTopInventory();
        InventoryHolder holder = top.getHolder();
        if (holder instanceof MenuHolder.Main m) populateMain(top, m, p);
        else if (holder instanceof MenuHolder.Category c) populateCategory(top, c, p);
    }

    /** Closes every open shop menu (sell menu returns its items via the close listener). */
    public void closeAllMenus() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof MenuHolder) p.closeInventory();
        }
    }

    // ================================================================ building blocks

    private void frame(Inventory inv) {
        int size = inv.getSize();
        int rows = size / 9;
        ItemStack border = filler(cfg.border());
        ItemStack accent = filler(cfg.accent());
        ItemStack inner = filler(cfg.filler());
        for (int i = 0; i < size; i++) {
            int row = i / 9, col = i % 9;
            boolean vertEdge = row == 0 || row == rows - 1;
            boolean horizEdge = col == 0 || col == 8;
            if (vertEdge && horizEdge) inv.setItem(i, accent);
            else if (vertEdge || horizEdge) inv.setItem(i, border);
            else inv.setItem(i, inner);
        }
    }

    private ItemStack filler(Material material) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(Text.gui("&r "));
        meta.addItemFlags(ItemFlag.values());
        stack.setItemMeta(meta);
        return stack;
    }

    private ItemStack button(String key, Material fallback, Object... pairs) {
        ShopConfig.Button b = cfg.button(key, fallback);
        return icon(b.material(), Text.replace(b.name(), pairs), Text.replace(b.lore(), pairs), false);
    }

    private ItemStack icon(Material material, String name, List<String> lore, boolean glow) {
        ItemStack stack = new ItemStack(material);
        decorate(stack, name, lore, glow);
        return stack;
    }

    private void decorate(ItemStack stack, String name, List<String> lore, boolean glow) {
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(Text.gui(name));
        meta.lore(Text.gui(lore));
        meta.addItemFlags(ItemFlag.values());
        if (glow) meta.setEnchantmentGlintOverride(true);
        stack.setItemMeta(meta);
    }
}
