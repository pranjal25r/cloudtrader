package com.cloudtrader.portfolio;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PortfolioServiceTest {

    private TrackingExecution execution;
    private TrackingMarketClient market;
    private PortfolioService service;

    @BeforeEach
    void setUp() {
        execution = new TrackingExecution();
        market = new TrackingMarketClient();
        service = new PortfolioService(new TradeRepository(null), execution, market);
    }

    @Test
    void rejectsNullAndBlankSymbolsBeforeCallingDependencies() {
        assertEquals(HttpStatus.BAD_REQUEST,
                assertThrows(ResponseStatusException.class, () -> service.placeTrade(null)).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST,
                assertThrows(ResponseStatusException.class,
                        () -> service.placeTrade(new TradeRequest("  ", "BUY", 1))).getStatusCode());
        assertEquals(0, market.calls);
        assertEquals(0, execution.calls);
    }

    @Test
    void rejectsInvalidSidesAndNonPositiveQuantities() {
        assertEquals(HttpStatus.BAD_REQUEST,
                assertThrows(ResponseStatusException.class,
                        () -> service.placeTrade(new TradeRequest("AAPL", "HOLD", 1))).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST,
                assertThrows(ResponseStatusException.class,
                        () -> service.placeTrade(new TradeRequest("AAPL", "BUY", 0))).getStatusCode());
        assertEquals(0, market.calls);
        assertEquals(0, execution.calls);
    }

    private static final class TrackingExecution extends TradeExecutionService {
        private int calls;

        private TrackingExecution() {
            super(new TradeRepository(null));
        }

        @Override
        public Trade execute(String symbol, String side, int quantity, BigDecimal price) {
            calls++;
            return new Trade(symbol, side, quantity, price, LocalDateTime.now());
        }
    }

    private static final class TrackingMarketClient extends MarketClient {
        private int calls;

        private TrackingMarketClient() {
            super(RestClient.builder(), "http://localhost", Duration.ofSeconds(1), Duration.ofSeconds(1));
        }

        @Override
        public BigDecimal latestPrice(String symbol) {
            calls++;
            return new BigDecimal("100.00");
        }
    }
}
