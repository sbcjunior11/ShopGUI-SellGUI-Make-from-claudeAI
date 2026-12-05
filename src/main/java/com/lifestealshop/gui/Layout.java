package com.lifestealshop.gui;

/** Slot constants shared by the menu builder and the click listener. */
final class Layout {

    private Layout() {}

    // Shared
    static final int HEADER = 4;

    // Main menu (54)
    static final int MAIN_SELL = 47;
    static final int MAIN_CLOSE = 49;
    static final int MAIN_SELLALL = 51;

    // Category menu (54)
    static final int CAT_BACK = 45;
    static final int CAT_PREV = 47;
    static final int CAT_BALANCE = 49;
    static final int CAT_NEXT = 51;
    static final int CAT_CLOSE = 53;

    /** Rows 1-4, columns 1-7 = 28 item slots per page. */
    static final int[] ITEM_SLOTS;
    static {
        ITEM_SLOTS = new int[28];
        int n = 0;
        for (int row = 1; row <= 4; row++) {
            for (int col = 1; col <= 7; col++) ITEM_SLOTS[n++] = row * 9 + col;
        }
    }

    // Confirm menu (27)
    static final int CONFIRM_YES = 11;
    static final int CONFIRM_ITEM = 13;
    static final int CONFIRM_NO = 15;

    // Sell menu (54): rows 0-4 are free slots, row 5 is the control bar
    static final int SELL_SLOTS = 45;
    static final int SELL_BACK = 45;
    static final int SELL_BUTTON = 49;
    static final int SELL_CLOSE = 53;
}
