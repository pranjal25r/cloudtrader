package com.cloudtrader.portfolio;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;

/** The part of market-service's answer that we need. Extra fields (like recordedAt) are ignored. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record MarketPrice(String symbol, BigDecimal price) {
}
