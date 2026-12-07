package com.cloudtrader.portfolio;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Tests monetary aggregation and valuation with exact decimal values. */
class PortfolioCalculatorTest {

    private static BigDecimal money(String value) {
        return new BigDecimal(value);
    }

    private static Trade trade(String symbol, String side, int quantity, String price) {
        return new Trade(symbol, side, quantity, money(price), LocalDateTime.parse("2026-01-01T00:00:00"));
    }

    @Test
    void buysAndSellsAreAddedUpPerStock() {
        List<Position> positions = PortfolioCalculator.aggregateInJava(List.of(
                trade("AAPL", "BUY", 10, "100.00"),
                trade("AAPL", "SELL", 4, "110.00"),
                trade("MSFT", "BUY", 2, "400.00")));

        assertEquals(List.of(
                new Position("AAPL", 6, money("560.00")),
                new Position("MSFT", 2, money("800.00"))), positions);
    }

    @Test
    void partialSaleUsesExactDecimalArithmetic() {
        List<Position> positions = PortfolioCalculator.aggregateInJava(List.of(
                trade("AAPL", "BUY", 3, "10.10"),
                trade("AAPL", "SELL", 1, "10.35")));
        Holding holding = PortfolioCalculator.withPrices(positions, Map.of("AAPL", money("10.50"))).get(0);

        assertEquals(2, holding.quantity());
        assertEquals(money("19.95"), holding.netInvested());
        assertEquals(money("21.00"), holding.marketValue());
        assertEquals(money("1.05"), holding.pnl());
    }

    @Test
    void fullySoldStockKeepsItsCumulativeCashFlowPnl() {
        List<Position> positions = PortfolioCalculator.aggregateInJava(List.of(
                trade("TSLA", "BUY", 5, "50.00"),
                trade("TSLA", "SELL", 5, "60.00")));
        Holding holding = PortfolioCalculator.withPrices(positions, Map.of("TSLA", money("99.99"))).get(0);

        assertEquals(0, holding.quantity());
        assertEquals(money("-50.00"), holding.netInvested());
        assertEquals(money("50.00"), holding.pnl());
    }

    @Test
    void refusesToValueAHoldingWithoutAMarketPrice() {
        Position position = new Position("AAPL", 1, money("10.00"));
        assertThrows(IllegalArgumentException.class,
                () -> PortfolioCalculator.withPrices(List.of(position), Map.of()));
    }
}
