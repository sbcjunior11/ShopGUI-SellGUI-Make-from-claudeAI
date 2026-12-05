package com.lifestealshop.util;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Currency maths done with BigDecimal to avoid floating point drift. */
public final class Money {

    private Money() {}

    public static double round(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }

    public static double multiply(double price, int quantity) {
        return BigDecimal.valueOf(price)
                .multiply(BigDecimal.valueOf(quantity))
                .setScale(2, RoundingMode.HALF_UP)
                .doubleValue();
    }
}
