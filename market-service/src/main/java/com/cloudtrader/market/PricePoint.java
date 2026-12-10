package com.cloudtrader.market;

import java.time.LocalDateTime;
import java.math.BigDecimal;

/** One price tick, as returned by the API. */
public record PricePoint(String symbol, BigDecimal price, LocalDateTime recordedAt) {
}
