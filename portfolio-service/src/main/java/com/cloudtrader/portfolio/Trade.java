package com.cloudtrader.portfolio;

import java.time.LocalDateTime;
import java.math.BigDecimal;

/** One buy or sell, as stored in the trades table. */
public record Trade(String symbol, String side, int quantity, BigDecimal price, LocalDateTime tradedAt) {
}
