package com.cloudtrader.portfolio;

import java.math.BigDecimal;

/**
 * The result of adding up all trades for one stock.
 *   quantity    = shares bought - shares sold
 *   netInvested = money spent on buys - money received from sells
 */
public record Position(String symbol, long quantity, BigDecimal netInvested) {
}
