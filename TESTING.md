# In-game test checklist

Run on a test server with Vault + EssentialsX before going live. Use two accounts (one OP, one default).

## 1. Startup / console
- [ ] Server starts, log shows "Hooked into Vault economy" and "Loaded 10 categories / ~97 items".
- [ ] No warnings other than intentional ones (disabled heart item is silent; items with `enabled: false` are skipped).
- [ ] Break something on purpose in shop.yml (negative price, bad material) -> clear warning, plugin keeps running.

## 2. Every category
- [ ] `/shop` opens; all 10 category icons present, frame has no empty slots.
- [ ] Click each category; items render, names/lore/prices correct, Back and Close work.
- [ ] Premium items are gold with glow. Potion icons show the right potion.

## 3. Buy / sell
- [ ] Left-click buys 1; balance in lore/header updates.
- [ ] Right-click sells 1; "You own" updates.
- [ ] Shift+Left shows confirm screen -> Confirm buys a full stack; Cancel returns to the category.
- [ ] Shift+Right shows confirm screen -> sells all owned.
- [ ] `/shop sell`: drop items in, estimate updates, Sell pays and clears only sellable items; close returns the rest.
- [ ] `/shop sellall` sells the main inventory (hotbar skipped by default).

## 4. Insufficient balance
- [ ] Set balance to $0 -> buying shows "You need X but only have Y", nothing is taken.

## 5. Full inventory
- [ ] Fill inventory with junk -> buying says not enough space and the balance is unchanged.
- [ ] Partial space: buy a stack with only half a stack of room -> refused, no charge.

## 6. Permissions
- [ ] Default user cannot `/shop reload`; tab-complete hides `reload`.
- [ ] Add `permission:` to a category/item -> locked for default user, available once granted.
- [ ] Remove `lifestealshop.sell` -> `/shop sell` and the Sell Menu button are denied.

## 7. Commands
- [ ] `/shop`, `/shop sell`, `/shop sellall`, `/shop help`, `/shop reload`, `/shop weapons` all work; tab completion offers them.
- [ ] From console: `/shop` -> "players only"; `/shop reload` works.

## 8. Transaction security
- [ ] Inside any static menu try: shift-click, number keys (1-9), double-click, drag, drop (Q), creative middle-click -> nothing can be taken.
- [ ] Sell menu: shift-click items from your inventory (none land in the bottom row); double-click a glass pane (nothing); drag across the bottom row (cancelled).
- [ ] Rename/enchant an item that is normally sellable -> it is NOT sold.
- [ ] Open the sell menu with items, then `/shop reload` as OP -> items are returned to you.
- [ ] Open the sell menu with items and disconnect -> items are in your inventory when you rejoin.
- [ ] Spam-click a buy button -> no duplicate or lost money.
- [ ] Enable the heart item (see README) with limit-per-player 1 -> second purchase is refused.

## 9. Console
- [ ] No exceptions in the console at any point above.
