package com.cloudtrader.market;

import java.math.BigDecimal;

/** Summary of all stored history for one stock: lowest, highest, average price and number of ticks. */
public record PriceStats(String symbol, BigDecimal low, BigDecimal high, BigDecimal average, long ticks) {
}
