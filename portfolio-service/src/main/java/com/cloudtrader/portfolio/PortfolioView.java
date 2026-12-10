package com.cloudtrader.portfolio;

import java.util.List;
import java.math.BigDecimal;

/** What GET /portfolio returns. calculationMs = time spent adding up the trades. */
public record PortfolioView(String method, double calculationMs, List<Holding> holdings,
                            BigDecimal totalMarketValue, BigDecimal totalPnl) {
}
