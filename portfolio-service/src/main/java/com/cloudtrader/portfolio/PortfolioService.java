package com.cloudtrader.portfolio;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The business rules: validating trade requests and building the portfolio view. */
@Service
public class PortfolioService {

    private final TradeRepository trades;
    private final TradeExecutionService execution;
    private final MarketClient market;

    public PortfolioService(TradeRepository trades, TradeExecutionService execution, MarketClient market) {
        this.trades = trades;
        this.execution = execution;
        this.market = market;
    }

    /** Fetch price before starting the short, lock-protected database transaction. */
    public Trade placeTrade(TradeRequest request) {
        if (request == null || request.symbol() == null || request.side() == null) {
            throw badRequest("symbol and side are required");
        }
        String symbol = request.symbol().trim().toUpperCase(Locale.ROOT);
        String side = request.side().trim().toUpperCase(Locale.ROOT);
        if (symbol.isBlank() || symbol.length() > 10) {
            throw badRequest("symbol must contain between 1 and 10 characters");
        }
        if (!side.equals("BUY") && !side.equals("SELL")) {
            throw badRequest("side must be BUY or SELL");
        }
        if (request.quantity() <= 0) {
            throw badRequest("quantity must be more than 0");
        }

        BigDecimal price = market.latestPrice(symbol);
        return execution.execute(symbol, side, request.quantity(), price);
    }

    public List<Trade> recentTrades(int limit) {
        return trades.recent(Math.max(1, Math.min(limit, 500)));
    }

    /**
     * method = "sql"  -> MySQL aggregates trades
     * method = "java" -> the benchmark comparison that aggregates in Java
     */
    public PortfolioView portfolio(String method) {
        boolean useJava = "java".equalsIgnoreCase(method);

        long start = System.nanoTime();
        List<Position> positions = useJava
                ? PortfolioCalculator.aggregateInJava(trades.allTrades())
                : trades.positionsInSql();
        double calculationMs = (System.nanoTime() - start) / 1_000_000.0;

        Map<String, BigDecimal> prices = market.latestPrices();
        for (Position position : positions) {
            if (!prices.containsKey(position.symbol())) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "market-service returned no price for " + position.symbol());
            }
        }
        List<Holding> holdings = PortfolioCalculator.withPrices(positions, prices);

        BigDecimal totalValue = holdings.stream().map(Holding::marketValue)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalPnl = holdings.stream().map(Holding::pnl)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new PortfolioView(useJava ? "java" : "sql", Math.round(calculationMs * 100.0) / 100.0,
                holdings, PortfolioCalculator.round(totalValue), PortfolioCalculator.round(totalPnl));
    }

    private ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
