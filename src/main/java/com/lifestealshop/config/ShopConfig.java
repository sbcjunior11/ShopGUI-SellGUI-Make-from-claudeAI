package com.lifestealshop.config;

import com.lifestealshop.model.ShopCategory;
import com.lifestealshop.model.ShopItem;
import com.lifestealshop.util.Money;
import com.lifestealshop.util.Text;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionType;

import java.io.File;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.*;

/**
 * Loads config.yml (settings, GUI look, messages) and shop.yml (categories + items).
 * All values are validated here so the rest of the plugin can trust them.
 */
public final class ShopConfig {

    public record Button(Material material, String name, List<String> lore) {}

    private static final List<Integer> PREFERRED_CATEGORY_SLOTS = List.of(20, 21, 22, 23, 24, 29, 30, 31, 32, 33);

    private final JavaPlugin plugin;
    private final DecimalFormat moneyFormat = new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(Locale.US));
    private final Map<String, Button> buttonCache = new HashMap<>();
    private FileConfiguration cfg;

    private String prefix = "";
    private String currencyPrefix = "$";
    private String currencySuffix = "";
    private boolean confirmQuick = true;
    private boolean sounds = true;
    private boolean sellAllIncludeHotbar = false;
    private boolean enforceSellBelowBuy = true;
    private boolean allowHeartItems = false;
    private int quickBuyAmount = 64;
    private long clickCooldownMs = 150;

    private List<ShopCategory> categories = List.of();
    private Map<String, ShopCategory> categoriesById = Map.of();
    private Map<Material, List<ShopItem>> sellIndex = Map.of();
    private int itemCount = 0;

    public ShopConfig(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    // ---------------------------------------------------------------- loading

    public void reload() {
        plugin.saveDefaultConfig();
        plugin.reloadConfig();
        cfg = plugin.getConfig();
        buttonCache.clear();

        prefix = cfg.getString("messages.prefix", "");
        currencyPrefix = cfg.getString("settings.currency-prefix", "$");
        currencySuffix = cfg.getString("settings.currency-suffix", "");
        confirmQuick = cfg.getBoolean("settings.confirm-quick-transactions", true);
        sounds = cfg.getBoolean("settings.sounds", true);
        sellAllIncludeHotbar = cfg.getBoolean("settings.sell-all-include-hotbar", false);
        enforceSellBelowBuy = cfg.getBoolean("settings.enforce-sell-below-buy", true);
        allowHeartItems = cfg.getBoolean("lifesteal.allow-heart-items", false);
        quickBuyAmount = Math.max(1, Math.min(64, cfg.getInt("settings.quick-buy-amount", 64)));
        clickCooldownMs = Math.max(0, cfg.getLong("settings.click-cooldown-ms", 150));

        loadShop();
    }

    private void loadShop() {
        File file = new File(plugin.getDataFolder(), "shop.yml");
        if (!file.exists()) plugin.saveResource("shop.yml", false);
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);

        List<ShopCategory> loaded = new ArrayList<>();
        Map<String, ShopCategory> byId = new LinkedHashMap<>();
        Map<Material, List<ShopItem>> index = new EnumMap<>(Material.class);
        int items = 0;

        ConfigurationSection root = yaml.getConfigurationSection("categories");
        if (root == null) {
            plugin.getLogger().warning("shop.yml has no 'categories' section - the shop will be empty.");
        } else {
            // Pass 1: reserve explicit, valid, unique menu slots.
            Set<Integer> used = new HashSet<>();
            Map<String, Integer> explicit = new HashMap<>();
            for (String id : root.getKeys(false)) {
                ConfigurationSection cs = root.getConfigurationSection(id);
                if (cs == null || !cs.getBoolean("enabled", true)) continue;
                int slot = cs.getInt("slot", -1);
                if (isValidMenuSlot(slot) && used.add(slot)) explicit.put(id, slot);
            }
            Iterator<Integer> free = freeSlots(used).iterator();

            // Pass 2: build categories.
            for (String id : root.getKeys(false)) {
                ConfigurationSection cs = root.getConfigurationSection(id);
                if (cs == null || !cs.getBoolean("enabled", true)) continue;

                Integer slot = explicit.get(id);
                if (slot == null) {
                    if (!free.hasNext()) {
                        plugin.getLogger().warning("No free menu slot for category '" + id + "' - skipped.");
                        continue;
                    }
                    slot = free.next();
                }

                String catPerm = cs.getString("permission", "");
                List<ShopItem> catItems = new ArrayList<>();
                ConfigurationSection itemsSec = cs.getConfigurationSection("items");
                if (itemsSec != null) {
                    for (String itemId : itemsSec.getKeys(false)) {
                        ConfigurationSection is = itemsSec.getConfigurationSection(itemId);
                        if (is == null) {
                            plugin.getLogger().warning("Item '" + id + "." + itemId + "' is not a section - skipped.");
                            continue;
                        }
                        ShopItem item = parseItem(id, itemId, catPerm, is);
                        if (item == null) continue;
                        catItems.add(item);
                        items++;
                        if (item.canSell()) index.computeIfAbsent(item.material(), k -> new ArrayList<>()).add(item);
                    }
                }

                String name = cs.getString("name", Text.prettify(id));
                ShopCategory category = new ShopCategory(
                        id.toLowerCase(Locale.ROOT),
                        name,
                        lines(cs, "description"),
                        material(cs.getString("icon"), Material.CHEST),
                        cs.getBoolean("glow", false),
                        slot,
                        catPerm == null ? "" : catPerm,
                        cs.getString("title", "&8» &f" + name),
                        List.copyOf(catItems));
                loaded.add(category);
                byId.put(category.id(), category);
            }
        }

        this.categories = List.copyOf(loaded);
        this.categoriesById = byId;
        this.sellIndex = index;
        this.itemCount = items;
    }

    private ShopItem parseItem(String catId, String itemId, String catPerm, ConfigurationSection s) {
        String ctx = catId + "." + itemId;
        if (!s.getBoolean("enabled", true)) return null;

        Material mat = Material.matchMaterial(s.getString("material", itemId));
        if (mat == null || !mat.isItem() || mat.isAir()) {
            plugin.getLogger().warning("[" + ctx + "] unknown or non-item material - skipped.");
            return null;
        }

        ItemStack template = new ItemStack(mat);
        String potion = s.getString("potion");
        if (potion != null && !potion.isBlank()) {
            PotionType type = Registry.POTION.get(NamespacedKey.minecraft(potion.toLowerCase(Locale.ROOT)));
            if (type == null || !(template.getItemMeta() instanceof PotionMeta pm)) {
                plugin.getLogger().warning("[" + ctx + "] invalid potion type '" + potion + "' - skipped.");
                return null;
            }
            pm.setBasePotionType(type);
            template.setItemMeta(pm);
        }

        double buy = price(s, "buy", ctx);
        double sell = price(s, "sell", ctx);

        List<String> commands = new ArrayList<>();
        for (String c : s.getStringList("commands")) if (!c.isBlank()) commands.add(c.trim());
        if (s.isList("commands") && commands.isEmpty()) {
            plugin.getLogger().warning("[" + ctx + "] has an empty 'commands' list - skipped. "
                    + "Add the command your plugin uses, or remove the key.");
            return null;
        }
        if (!commands.isEmpty()) sell = 0; // command items can never be sold back

        int limit = Math.max(0, s.getInt("limit-per-player", 0));
        long cooldown = Math.max(0, s.getLong("cooldown-seconds", 0));

        boolean heart = s.getBoolean("heart", false);
        if (heart) {
            if (!allowHeartItems) {
                plugin.getLogger().info("[" + ctx + "] is a heart item but lifesteal.allow-heart-items is false - not loaded.");
                return null;
            }
            if (limit == 0 && cooldown == 0) {
                plugin.getLogger().severe("[" + ctx + "] heart items MUST set limit-per-player and/or "
                        + "cooldown-seconds so hearts cannot be bought without limit - not loaded.");
                return null;
            }
            if (commands.isEmpty()) {
                plugin.getLogger().warning("[" + ctx + "] heart items need a 'commands' list - not loaded.");
                return null;
            }
        }

        if (enforceSellBelowBuy && buy > 0 && sell > buy) {
            plugin.getLogger().warning("[" + ctx + "] sell price is higher than buy price (money exploit) - "
                    + "sell price lowered to " + buy + ".");
            sell = buy;
        }
        if (buy <= 0 && sell <= 0) {
            plugin.getLogger().warning("[" + ctx + "] has neither a valid buy nor sell price - skipped.");
            return null;
        }

        List<String> permissions = new ArrayList<>();
        if (catPerm != null && !catPerm.isBlank()) permissions.add(catPerm);
        String itemPerm = s.getString("permission", "");
        if (itemPerm != null && !itemPerm.isBlank()) permissions.add(itemPerm);

        int maxStack = Math.max(1, template.getMaxStackSize());
        int defaultQuick = maxStack > 1 ? Math.min(quickBuyAmount, maxStack) : 1;
        int quick = commands.isEmpty() ? Math.max(1, Math.min(maxStack, s.getInt("quick-amount", defaultQuick))) : 1;

        boolean premium = s.getBoolean("premium", false);
        String uid = (catId + "_" + itemId).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]", "_");

        return new ShopItem(
                uid,
                itemId,
                catId.toLowerCase(Locale.ROOT),
                mat,
                template,
                s.getString("name", Text.prettify(itemId)),
                lines(s, "desc"),
                buy,
                sell,
                List.copyOf(permissions),
                premium,
                s.getBoolean("glow", premium),
                quick,
                List.copyOf(commands),
                limit,
                cooldown,
                heart);
    }

    /** Negative / NaN / infinite prices are rejected; 0 or missing = not available. */
    private double price(ConfigurationSection s, String key, String ctx) {
        if (!s.contains(key)) return 0;
        double v = s.getDouble(key, 0);
        if (!Double.isFinite(v) || v < 0) {
            plugin.getLogger().warning("[" + ctx + "] invalid " + key + " price '" + s.get(key) + "' - disabled.");
            return 0;
        }
        return Money.round(v);
    }

    private List<String> lines(ConfigurationSection s, String key) {
        if (s.isList(key)) return s.getStringList(key);
        String single = s.getString(key);
        return single == null || single.isBlank() ? List.of() : List.of(single);
    }

    private static boolean isValidMenuSlot(int slot) {
        return slot >= 10 && slot <= 43 && slot % 9 != 0 && slot % 9 != 8;
    }

    private static List<Integer> freeSlots(Set<Integer> used) {
        List<Integer> out = new ArrayList<>();
        for (int s : PREFERRED_CATEGORY_SLOTS) if (!used.contains(s)) out.add(s);
        for (int s = 10; s <= 43; s++) {
            if (isValidMenuSlot(s) && !used.contains(s) && !PREFERRED_CATEGORY_SLOTS.contains(s)) out.add(s);
        }
        return out;
    }

    // ---------------------------------------------------------------- shop data

    public List<ShopCategory> categories() { return categories; }

    public ShopCategory findCategory(String id) {
        return id == null ? null : categoriesById.get(id.toLowerCase(Locale.ROOT));
    }

    public List<ShopItem> sellCandidates(Material material) {
        return sellIndex.getOrDefault(material, List.of());
    }

    public int itemCount() { return itemCount; }

    // ---------------------------------------------------------------- settings

    public boolean confirmQuick() { return confirmQuick; }
    public boolean sellAllIncludeHotbar() { return sellAllIncludeHotbar; }
    public long clickCooldownMs() { return clickCooldownMs; }

    public String money(double amount) {
        return currencyPrefix + moneyFormat.format(amount) + currencySuffix;
    }

    // ---------------------------------------------------------------- GUI look

    public String guiString(String key, String def) { return cfg.getString("gui." + key, def); }

    public Material border() { return material(cfg.getString("gui.border-material"), Material.BLACK_STAINED_GLASS_PANE); }
    public Material accent() { return material(cfg.getString("gui.accent-material"), Material.GREEN_STAINED_GLASS_PANE); }
    public Material filler() { return material(cfg.getString("gui.filler-material"), Material.BLACK_STAINED_GLASS_PANE); }

    public String lore(String key, Object... pairs) {
        return Text.replace(cfg.getString("gui.lore." + key, ""), pairs);
    }

    public Button button(String key, Material fallback) {
        return buttonCache.computeIfAbsent(key, k -> {
            ConfigurationSection s = cfg.getConfigurationSection("gui.buttons." + k);
            if (s == null) return new Button(fallback, "&f" + Text.prettify(k), List.of());
            return new Button(material(s.getString("material"), fallback),
                    s.getString("name", "&f" + Text.prettify(k)),
                    s.getStringList("lore"));
        });
    }

    public Material material(String name, Material fallback) {
        if (name == null || name.isBlank()) return fallback;
        Material m = Material.matchMaterial(name.trim());
        return (m != null && m.isItem() && !m.isAir()) ? m : fallback;
    }

    // ---------------------------------------------------------------- messages & sounds

    private String raw(String key) {
        return cfg.getString("messages." + key, "&cMissing message: " + key);
    }

    public void send(CommandSender to, String key, Object... pairs) {
        to.sendMessage(Text.chat(prefix + Text.replace(raw(key), pairs)));
    }

    public void sendRaw(CommandSender to, String key, Object... pairs) {
        to.sendMessage(Text.chat(Text.replace(raw(key), pairs)));
    }

    public void sound(Player p, boolean success) {
        if (!sounds) return;
        if (success) p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.6f, 1.3f);
        else p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
    }

    public void clickSound(Player p) {
        if (sounds) p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.2f);
    }
}
