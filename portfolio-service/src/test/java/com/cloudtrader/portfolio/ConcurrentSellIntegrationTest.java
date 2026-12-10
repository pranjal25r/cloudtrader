package com.cloudtrader.portfolio;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.web.server.ResponseStatusException;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Runs against MySQL when MYSQL_TEST_URL is configured; otherwise it is skipped. */
@SpringJUnitConfig(ConcurrentSellIntegrationTest.Config.class)
@EnabledIfEnvironmentVariable(named = "MYSQL_TEST_URL", matches = "jdbc:mysql://.+")
class ConcurrentSellIntegrationTest {

    @Configuration
    @EnableTransactionManagement
    static class Config {
        @Bean
        DataSource dataSource() {
            return new DriverManagerDataSource(System.getenv("MYSQL_TEST_URL"),
                    System.getenv("MYSQL_TEST_USER"), System.getenv("MYSQL_TEST_PASSWORD"));
        }

        @Bean
        JdbcTemplate jdbcTemplate(DataSource dataSource) {
            return new JdbcTemplate(dataSource);
        }

        @Bean
        PlatformTransactionManager transactionManager(DataSource dataSource) {
            return new DataSourceTransactionManager(dataSource);
        }

        @Bean
        TradeRepository tradeRepository(JdbcTemplate jdbcTemplate) {
            return new TradeRepository(jdbcTemplate);
        }

        @Bean
        TradeExecutionService tradeExecutionService(TradeRepository repository) {
            return new TradeExecutionService(repository);
        }
    }

    @org.springframework.beans.factory.annotation.Autowired
    private JdbcTemplate jdbc;

    @org.springframework.beans.factory.annotation.Autowired
    private TradeRepository trades;

    @org.springframework.beans.factory.annotation.Autowired
    private TradeExecutionService execution;

    @BeforeEach
    void resetLedger() {
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS trades (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    symbol VARCHAR(10) NOT NULL,
                    side VARCHAR(4) NOT NULL,
                    quantity INT NOT NULL,
                    price DECIMAL(12,2) NOT NULL,
                    traded_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
                    INDEX idx_symbol (symbol)
                )
                """);
        jdbc.execute("CREATE TABLE IF NOT EXISTS trade_symbol_locks (symbol VARCHAR(10) PRIMARY KEY)");
        jdbc.update("DELETE FROM trades");
        jdbc.update("DELETE FROM trade_symbol_locks");
        trades.save("AAPL", "BUY", 10, new BigDecimal("100.00"));
    }

    @Test
    void onlyOneOfTwoCompetingSellsCanUseTheSameShares() throws Exception {
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService workers = Executors.newFixedThreadPool(2);
        try {
            Future<String> first = workers.submit(() -> attemptSell(ready, start));
            Future<String> second = workers.submit(() -> attemptSell(ready, start));

            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();
            List<String> outcomes = List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));

            assertEquals(1, outcomes.stream().filter("accepted"::equals).count());
            assertEquals(1, outcomes.stream().filter("rejected"::equals).count());
            assertEquals(3L, trades.sharesHeld("AAPL"));
        } finally {
            start.countDown();
            workers.shutdownNow();
        }
    }

    @Test
    void sqlAggregationMatchesTheJavaReferenceForDecimalTrades() {
        trades.save("MSFT", "BUY", 3, new BigDecimal("10.10"));
        trades.save("MSFT", "SELL", 1, new BigDecimal("10.35"));

        assertEquals(PortfolioCalculator.aggregateInJava(trades.allTrades()), trades.positionsInSql());
    }

    private String attemptSell(CountDownLatch ready, CountDownLatch start) throws InterruptedException {
        ready.countDown();
        start.await();
        try {
            execution.execute("AAPL", "SELL", 7, new BigDecimal("101.00"));
            return "accepted";
        } catch (ResponseStatusException e) {
            return "rejected";
        }
    }
}
