# LifestealShop

Premium custom-GUI shop for Lifesteal SMP servers. Paper 1.21.x, Java 21, Vault.

## Build
```
mvn clean package
```
Output: `target/LifestealShop-1.0.0.jar` -> drop into `plugins/`. Requires Vault + any Vault-compatible economy plugin (EssentialsX, CMI, ...).

If your server is not Paper 1.21.4+, change the `paper-api` version in `pom.xml` (and `api-version` in `plugin.yml`).

## Commands & permissions
| Command | Permission | Default |
|---|---|---|
| `/shop` | `lifestealshop.use` | everyone |
| `/shop <category>` | `lifestealshop.use` (+ category `permission` if set) | everyone |
| `/shop sell` | `lifestealshop.sell` | everyone |
| `/shop sellall` | `lifestealshop.sellall` | everyone |
| `/shop reload` | `lifestealshop.admin` | op |
| `/shop help` | none | everyone |

Per-category and per-item permissions are optional keys in `shop.yml`.

## Controls
- **Left-click** buy x1 - **Right-click** sell x1
- **Shift + Left-click** buy a stack (confirmation screen)
- **Shift + Right-click** sell everything you own of that item (confirmation screen)

## Configuration
- `config.yml` - currency, GUI titles, glass materials, every button icon/name/lore, every message, heart-item master switch.
- `shop.yml` - categories, slots, icons, items, prices, descriptions, permissions, limits. ~100 items included.

`/shop reload` re-reads both files. Open menus are closed first so nobody trades at stale prices.

## Lifesteal / hearts
Heart items are **off by default** and cannot be unlimited:
1. `lifesteal.allow-heart-items: true` in `config.yml` (master switch)
2. `enabled: true` on the `heart` entry in `shop.yml`
3. add the console command from *your* Lifesteal plugin under `commands`
4. `limit-per-player` and/or `cooldown-seconds` is **required** - otherwise the item refuses to load.

Command items are bought one at a time, can never be sold back, and the player is refunded if the command fails to run.

## Safety design
- Every transaction is re-validated server-side at click time (price, permission, balance, limits, inventory space).
- Inventory space is checked before money is taken; money is withdrawn before items are given and refunded on any failure.
- Selling deposits money before removing items, so a failed deposit never costs items.
- Only plain items matching the configured template are sellable (no renamed / enchanted / damaged / custom-NBT items).
- Negative, NaN or infinite prices are rejected; sell price above buy price is clamped (`enforce-sell-below-buy`).
- Static menus cancel every click type, drag, number key, double-click and creative clone.
- Sell menu: control row is protected, shift-clicks are moved manually, leftover items are always returned on close/quit/reload/shutdown.
- Per-player click rate limit (`click-cooldown-ms`).

See `TESTING.md` for the in-game test checklist.
