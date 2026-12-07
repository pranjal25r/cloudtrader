package com.cloudtrader.market;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Runs against MySQL when MYSQL_TEST_URL is configured; otherwise it is skipped. */
@EnabledIfEnvironmentVariable(named = "MYSQL_TEST_URL", matches = "jdbc:mysql://.+")
class PriceRetentionIntegrationTest {

    private JdbcTemplate jdbc;
    private PriceRepository repository;

    @BeforeEach
    void setUp() {
        DataSource dataSource = new DriverManagerDataSource(
                System.getenv("MYSQL_TEST_URL"),
                System.getenv("MYSQL_TEST_USER"),
                System.getenv("MYSQL_TEST_PASSWORD"));
        jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS price_history (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    symbol VARCHAR(10) NOT NULL,
                    price DECIMAL(12,2) NOT NULL,
                    recorded_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
                    INDEX idx_symbol_id (symbol, id)
                )
                """);
        jdbc.update("DELETE FROM price_history");
        repository = new PriceRepository(jdbc);
    }

    @Test
    void keepsNewestRowsEvenWhenIdsHaveGaps() {
        repository.save("AAPL", new java.math.BigDecimal("10.00"));
        repository.save("AAPL", new java.math.BigDecimal("11.00"));
        repository.save("AAPL", new java.math.BigDecimal("12.00"));
        jdbc.update("DELETE FROM price_history WHERE id = 2");
        repository.save("AAPL", new java.math.BigDecimal("13.00"));
        repository.save("AAPL", new java.math.BigDecimal("14.00"));

        assertEquals(2, repository.deleteAllButNewest(2));
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM price_history", Integer.class));
        assertEquals(0, repository.deleteAllButNewest(2));
    }
}
