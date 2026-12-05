package com.lifestealshop.model;

import org.bukkit.Material;

import java.util.List;

public record ShopCategory(
        String id,
        String name,
        List<String> description,
        Material icon,
        boolean glow,
        int slot,
        String permission,
        String title,
        List<ShopItem> items) {
}
