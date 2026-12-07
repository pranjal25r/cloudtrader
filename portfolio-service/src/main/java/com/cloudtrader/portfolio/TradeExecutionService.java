package com.cloudtrader.portfolio;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Owns the short database transaction that checks holdings and records a trade. */
@Service
public class TradeExecutionService {

    private final TradeRepository trades;

    public TradeExecutionService(TradeRepository trades) {
        this.trades = trades;
    }

    @Transactional
    public Trade execute(String symbol, String side, int quantity, BigDecimal price) {
        trades.lockSymbol(symbol);
        if ("SELL".equals(side) && trades.sharesHeld(symbol) < quantity) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "You can't sell more " + symbol + " shares than you own");
        }
        trades.save(symbol, side, quantity, price);
        return new Trade(symbol, side, quantity, price, LocalDateTime.now());
    }
}
