package com.cloudtrader.portfolio;

import java.math.BigDecimal;

/** A Position plus the live price, so we can show market value and profit/loss. */
public record Holding(String symbol, long quantity, BigDecimal netInvested,
                      BigDecimal currentPrice, BigDecimal marketValue, BigDecimal pnl) {
}
