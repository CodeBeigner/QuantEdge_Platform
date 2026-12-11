package com.QuantPlatformApplication.QuantPlatformApplication.controller;

import com.QuantPlatformApplication.QuantPlatformApplication.client.BinanceHistoricalClient;
import com.QuantPlatformApplication.QuantPlatformApplication.engine.data.CandleSource;
import com.QuantPlatformApplication.QuantPlatformApplication.engine.data.EmptyCandleRangeException;
import com.QuantPlatformApplication.QuantPlatformApplication.engine.model.BacktestConfig;
import com.QuantPlatformApplication.QuantPlatformApplication.engine.model.Candle;
import com.QuantPlatformApplication.QuantPlatformApplication.engine.model.MultiTimeFrameBacktestResult;
import com.QuantPlatformApplication.QuantPlatformApplication.service.MultiTimeFrameBacktestService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/v1/backtests/multi-tf")
@RequiredArgsConstructor
public class MultiTimeFrameBacktestController {

    private final MultiTimeFrameBacktestService backtestService;
    private final CandleSource candleSource;
    private final BinanceHistoricalClient binanceClient;

    public record Request(Double initialCapital, Double slippageBps, String symbol, String timeframe,
                          LocalDate startDate, LocalDate endDate, Boolean useMetaFilter,
                          Double metaThreshold, String metaSymbol) {}

    @PostMapping
    public ResponseEntity<?> runBacktest(@RequestBody Request request) {
        double capital = request.initialCapital() == null ? 500 : request.initialCapital();
        double slippage = request.slippageBps() == null ? 5 : request.slippageBps();
        String symbol = BinanceHistoricalClient.toBinanceSymbol(request.symbol() == null ? "BTCUSDT" : request.symbol());
        String timeframe = request.timeframe() == null ? "15m" : request.timeframe();
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        LocalDate endDate = request.endDate() == null ? today : request.endDate();
        LocalDate startDate = request.startDate() == null ? endDate.minusMonths(3) : request.startDate();
        if (!Double.isFinite(capital) || capital <= 0 || !Double.isFinite(slippage) || slippage < 0 || slippage >= 10000) {
            return ResponseEntity.badRequest().body(Map.of("error", "Enter positive capital and slippage from 0 to below 10,000 bps"));
        }
        if (!"15m".equals(timeframe) || !symbol.matches("[A-Z0-9]{2,24}")) {
            return ResponseEntity.badRequest().body(Map.of("error", "Use a valid market symbol and 15-minute base candles"));
        }
        if (startDate.isAfter(endDate) || endDate.isAfter(today)) {
            return ResponseEntity.badRequest().body(Map.of("error", "Choose a UTC date range ending today or earlier"));
        }
        if (Boolean.TRUE.equals(request.useMetaFilter())) {
            return ResponseEntity.badRequest().body(Map.of("error", "Historical ML scoring requires an as-of model and feature snapshot"));
        }
        BacktestConfig config = BacktestConfig.builder().symbol(symbol).initialCapital(capital).slippageBps(slippage).build();
        Instant from = startDate.atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant end = endDate.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
        long endSeconds = Math.min(end.getEpochSecond(), Instant.now().getEpochSecond());
        Instant cutoff = Instant.ofEpochSecond(endSeconds - Math.floorMod(endSeconds, 900));
        List<Candle> candles;
        try {
            candles = candleSource.fetch(symbol, timeframe, startDate, endDate).stream()
                .filter(c -> !c.timestamp().isBefore(from) && c.timestamp().isBefore(cutoff)).toList();
        } catch (EmptyCandleRangeException e) {
            candles = List.of();
        }
        if (!coversWindow(candles, from, cutoff)) {
            try {
                candles = binanceClient.fetchCandles(symbol, timeframe, from, cutoff);
            } catch (RuntimeException e) {
                return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("error", "Historical candles are unavailable for the requested window"));
            }
        }
        if (!coversWindow(candles, from, cutoff)) {
            return ResponseEntity.unprocessableEntity().body(Map.of("error",
                "Incomplete 15-minute history for the selected dates. Choose a range with continuous candles."));
        }

        log.info("Running backtest with {} {} candles for {}, ${} capital, {} bps slippage",
            candles.size(), timeframe, symbol, capital, slippage);

        MultiTimeFrameBacktestResult result = backtestService.runBacktest(candles, config);
        return ResponseEntity.ok(result);
    }

    private static boolean coversWindow(List<Candle> candles, Instant from, Instant cutoff) {
        long count = ChronoUnit.SECONDS.between(from, cutoff) / 900;
        if (count == 0 || candles.size() != count) return false;
        for (int i = 0; i < candles.size(); i++) {
            if (!candles.get(i).timestamp().equals(from.plusSeconds(900L * i))) return false;
        }
        return true;
    }

    /**
     * Fetch raw candle data for frontend charts. Uses the live Binance REST
     * client because the frontend chart wants recent candles that may not yet
     * be seeded. This is a read-only convenience endpoint, not part of the
     * backtest data path.
     */
    @GetMapping("/candles")
    public ResponseEntity<List<Map<String, Object>>> getCandles(
            @RequestParam(defaultValue = "BTCUSDT") String symbol,
            @RequestParam(defaultValue = "15m") String interval,
            @RequestParam(defaultValue = "7") int days) {

        if (!List.of("15m", "1h", "4h").contains(interval) || days < 1 || days > 365) {
            return ResponseEntity.badRequest().build();
        }
        LocalDate to = LocalDate.now(ZoneOffset.UTC);
        LocalDate from = to.minusDays(days);

        List<Candle> candles = binanceClient.fetchCandles(
            BinanceHistoricalClient.toBinanceSymbol(symbol), interval, from, to);

        List<Map<String, Object>> result = candles.stream()
            .map(c -> Map.<String, Object>of(
                "time", c.timestamp().getEpochSecond(),
                "open", c.open(),
                "high", c.high(),
                "low", c.low(),
                "close", c.close(),
                "volume", c.volume()
            ))
            .toList();

        return ResponseEntity.ok(result);
    }
}
