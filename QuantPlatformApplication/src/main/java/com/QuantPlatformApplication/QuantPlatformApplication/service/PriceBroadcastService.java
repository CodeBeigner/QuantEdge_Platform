package com.QuantPlatformApplication.QuantPlatformApplication.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.time.Instant;
import java.math.RoundingMode;

/**
 * Broadcasts market data updates to WebSocket subscribers.
 * Runs every 5 seconds, pushing the latest data to /topic/prices.
 */
@Slf4j
@Service
public class PriceBroadcastService {

    private final SimpMessagingTemplate messagingTemplate;
    private final MarketDataService marketDataService;

    public PriceBroadcastService(SimpMessagingTemplate messagingTemplate,
            MarketDataService marketDataService) {
        this.messagingTemplate = messagingTemplate;
        this.marketDataService = marketDataService;
    }

    @Scheduled(fixedRate = 5000)
    public void broadcastPrices() {
        try {
            var symbols = marketDataService.getAvailableSymbols();
            for (String symbol : symbols) {
                Instant now = Instant.now();
                var last = marketDataService.fetchRecentData(symbol, 2).stream()
                        .filter(c -> !c.getTime().plusSeconds(900).isAfter(now)).reduce((a, b) -> b);
                if (last.isEmpty()) continue;
                var candle = last.get();
                if (candle.getOpen().signum() <= 0) continue;
                var change = candle.getClose().subtract(candle.getOpen());
                var changePercent = change.movePointRight(2).divide(candle.getOpen(), 4, RoundingMode.HALF_UP);
                var payload = Map.of("symbol", symbol, "price", candle.getClose(), "volume", candle.getVolume(),
                        "time", candle.getTime().toString(), "timestamp", candle.getTime().plusSeconds(900).toString(),
                        "change", change, "changePercent", changePercent);
                messagingTemplate.convertAndSend("/topic/prices/" + symbol, payload);
                messagingTemplate.convertAndSend("/topic/prices", payload);
            }
        } catch (Exception e) {
            log.debug("Price broadcast skipped: {}", e.getMessage());
        }
    }
}
