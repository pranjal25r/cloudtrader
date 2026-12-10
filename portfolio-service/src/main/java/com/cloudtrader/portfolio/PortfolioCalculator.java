package com.cloudtrader.portfolio;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The accounting model used by this simulator. P&L is market value of the
 * remaining shares minus net cash invested across all buys and sells. It is a
 * cash-flow measure, not broker-style realized/unrealized tax accounting.
 */
final class PortfolioCalculator {

    private static final BigDecimal ZERO = new BigDecimal("0.00");

    private PortfolioCalculator() {
    }

    static List<Position> aggregateInJava(List<Trade> trades) {
        Map<String, Long> quantities = new TreeMap<>();
        Map<String, BigDecimal> invested = new TreeMap<>();
        for (Trade trade : trades) {
            long sign = "BUY".equals(trade.side()) ? 1 : -1;
            quantities.merge(trade.symbol(), sign * trade.quantity(), Long::sum);
            BigDecimal tradeValue = trade.price().multiply(BigDecimal.valueOf(trade.quantity()));
            if (sign < 0) {
                tradeValue = tradeValue.negate();
            }
            invested.merge(trade.symbol(), tradeValue, BigDecimal::add);
        }

        List<Position> positions = new ArrayList<>();
        for (String symbol : quantities.keySet()) {
            positions.add(new Position(symbol, quantities.get(symbol), round(invested.get(symbol))));
        }
        return positions;
    }

    static List<Holding> withPrices(List<Position> positions, Map<String, BigDecimal> prices) {
        List<Holding> holdings = new ArrayList<>();
        for (Position position : positions) {
            BigDecimal price = prices.get(position.symbol());
            if (price == null) {
                throw new IllegalArgumentException("Missing market price for " + position.symbol());
            }
            BigDecimal marketValue = price.multiply(BigDecimal.valueOf(position.quantity()));
            BigDecimal pnl = marketValue.subtract(position.netInvested());
            holdings.add(new Holding(position.symbol(), position.quantity(), round(position.netInvested()),
                    round(price), round(marketValue), round(pnl)));
        }
        return holdings;
    }

    static BigDecimal round(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }
}
