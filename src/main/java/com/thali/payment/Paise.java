package com.thali.payment;

import java.math.BigDecimal;

/** Razorpay counts money in paise (1/100 of a rupee), always as a whole number. */
public final class Paise {

    private Paise() {
    }

    /** 451.50 -> 45150. Fails loudly if the amount has more than 2 decimals, rather than silently rounding someone's money. */
    public static long of(BigDecimal rupees) {
        return rupees.movePointRight(2).longValueExact();
    }
}
