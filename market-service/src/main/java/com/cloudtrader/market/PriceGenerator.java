package com.cloudtrader.market;

import java.util.Random;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Makes the next fake price from the current one.
 * Rule: move up or down by a random amount between -1% and +1%,
 * round to 2 decimals, and never drop below 1.00.
 *
 * Plain Java with no Spring and no database, so it is easy to unit test.
 */
public class PriceGenerator {

    static final BigDecimal MAX_MOVE = new BigDecimal("0.01"); // 1%
    static final BigDecimal MIN_PRICE = new BigDecimal("1.00");

    private final Random random;

    public PriceGenerator(Random random) {
        this.random = random;
    }

    public BigDecimal next(BigDecimal currentPrice) {
        BigDecimal change = BigDecimal.valueOf(random.nextDouble())
                .multiply(BigDecimal.valueOf(2))
                .subtract(BigDecimal.ONE)
                .multiply(MAX_MOVE);
        BigDecimal next = currentPrice.multiply(BigDecimal.ONE.add(change))
                .setScale(2, RoundingMode.HALF_UP);
        return next.max(MIN_PRICE);
    }
}
