package com.cloudtrader.market;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Checks the generated-price rules without a database or running server. */
class PriceGeneratorTest {

    private final PriceGenerator generator = new PriceGenerator(new Random(42));

    @Test
    void nextPriceMovesAtMostOnePercent() {
        BigDecimal price = new BigDecimal("100.00");
        for (int i = 0; i < 10_000; i++) {
            BigDecimal next = generator.next(price);
            BigDecimal maxRoundedMove = price.multiply(PriceGenerator.MAX_MOVE)
                    .add(new BigDecimal("0.005"));
            assertTrue(next.subtract(price).abs().compareTo(maxRoundedMove) <= 0,
                    "moved too far: " + price + " -> " + next);
            price = next;
        }
    }

    @Test
    void generatedPriceAlwaysHasTwoDecimalPlaces() {
        assertEquals(2, generator.next(new BigDecimal("123.45")).scale());
    }

    @Test
    void priceNeverDropsBelowOne() {
        assertTrue(generator.next(new BigDecimal("1.00")).compareTo(new BigDecimal("1.00")) >= 0);
        assertTrue(generator.next(new BigDecimal("0.50")).compareTo(new BigDecimal("1.00")) >= 0);
    }
}
