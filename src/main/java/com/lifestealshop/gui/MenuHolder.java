package com.lifestealshop.gui;

import com.lifestealshop.model.ShopCategory;
import com.lifestealshop.model.ShopItem;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.HashMap;
import java.util.Map;

/** Marker holders: the listener identifies shop inventories by holder type, never by title. */
public abstract class MenuHolder implements InventoryHolder {

    private Inventory inventory;

    void bind(Inventory inventory) { this.inventory = inventory; }

    @Override
    public Inventory getInventory() { return inventory; }

    public enum Mode { BUY, SELL }

    public static final class Main extends MenuHolder {
        private final Map<Integer, ShopCategory> categories = new HashMap<>();
        Map<Integer, ShopCategory> categories() { return categories; }
    }

    public static final class Category extends MenuHolder {
        private final ShopCategory category;
        private final Map<Integer, ShopItem> items = new HashMap<>();
        private int page;

        Category(ShopCategory category, int page) { this.category = category; this.page = page; }

        ShopCategory category() { return category; }
        Map<Integer, ShopItem> items() { return items; }
        int page() { return page; }
        void setPage(int page) { this.page = page; }
    }

    public static final class Confirm extends MenuHolder {
        private final Mode mode;
        private final ShopItem item;
        private final int quantity; // 0 = "all" when selling
        private final ShopCategory back;
        private final int backPage;

        Confirm(Mode mode, ShopItem item, int quantity, ShopCategory back, int backPage) {
            this.mode = mode; this.item = item; this.quantity = quantity; this.back = back; this.backPage = backPage;
        }

        Mode mode() { return mode; }
        ShopItem item() { return item; }
        int quantity() { return quantity; }
        ShopCategory back() { return back; }
        int backPage() { return backPage; }
    }

    public static final class Sell extends MenuHolder {}
}
