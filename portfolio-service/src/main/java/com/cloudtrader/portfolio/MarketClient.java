package com.cloudtrader.portfolio;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** portfolio-service obtains prices over HTTP and never reads market-service tables directly. */
@Component
public class MarketClient {

    private final RestClient http;

    public MarketClient(RestClient.Builder builder,
                        @Value("${market.url}") String marketUrl,
                        @Value("${market.connect-timeout:2s}") Duration connectTimeout,
                        @Value("${market.read-timeout:3s}") Duration readTimeout) {
        HttpClient jdkClient = HttpClient.newBuilder().connectTimeout(connectTimeout).build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(jdkClient);
        requestFactory.setReadTimeout(readTimeout);
        this.http = builder.baseUrl(marketUrl).requestFactory(requestFactory).build();
    }

    MarketClient(RestClient http) {
        this.http = http;
    }

    public BigDecimal latestPrice(String symbol) {
        try {
            MarketPrice price = http.get().uri("/prices/{symbol}", symbol)
                    .retrieve().body(MarketPrice.class);
            if (price == null) {
                throw badMarketResponse("market-service returned an empty price response");
            }
            String expectedSymbol = symbol.trim().toUpperCase(Locale.ROOT);
            String returnedSymbol = price.symbol() == null ? null : price.symbol().trim().toUpperCase(Locale.ROOT);
            if (!expectedSymbol.equals(returnedSymbol)) {
                throw badMarketResponse("market-service returned a price for a different symbol");
            }
            return validPrice(returnedSymbol, price.price());
        } catch (HttpClientErrorException.NotFound e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown symbol: " + symbol);
        } catch (RestClientException e) {
            throw marketDown(e);
        }
    }

    public Map<String, BigDecimal> latestPrices() {
        try {
            MarketPrice[] prices = http.get().uri("/prices").retrieve().body(MarketPrice[].class);
            if (prices == null || prices.length == 0) {
                throw badMarketResponse("market-service returned no prices");
            }
            Map<String, BigDecimal> map = new LinkedHashMap<>();
            for (MarketPrice price : prices) {
                if (price == null) {
                    throw badMarketResponse("market-service returned an invalid price row");
                }
                String symbol = price.symbol() == null ? null : price.symbol().trim().toUpperCase(Locale.ROOT);
                BigDecimal value = validPrice(symbol, price.price());
                if (map.putIfAbsent(symbol, value) != null) {
                    throw badMarketResponse("market-service returned duplicate symbols");
                }
            }
            return map;
        } catch (RestClientException e) {
            throw marketDown(e);
        }
    }

    private BigDecimal validPrice(String symbol, BigDecimal price) {
        if (symbol == null || symbol.isBlank() || price == null || price.signum() <= 0) {
            throw badMarketResponse("market-service returned an invalid price");
        }
        return price;
    }

    private ResponseStatusException badMarketResponse(String message) {
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY, message);
    }

    private ResponseStatusException marketDown(Exception cause) {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "market-service is not reachable", cause);
    }
}
