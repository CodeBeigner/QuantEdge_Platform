package com.QuantPlatformApplication.QuantPlatformApplication.service.pipeline;

import com.QuantPlatformApplication.QuantPlatformApplication.engine.model.MultiTimeFrameData;
import com.QuantPlatformApplication.QuantPlatformApplication.engine.model.RiskParameters;
import com.QuantPlatformApplication.QuantPlatformApplication.service.StrategyOrchestrator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.Arrays;
import com.QuantPlatformApplication.QuantPlatformApplication.repository.TradeLogRepository;
import java.util.List;

/**
 * Live paper-trading driver. Fires one minute after each quarter-hour UTC,
 * builds MultiTimeFrameData for each active symbol from Postgres, and invokes
 * StrategyOrchestrator.evaluateStrategies.
 *
 * Config:
 *   quantedge.paper.symbols     (default BTCUSDT,ETHUSDT)
 *   quantedge.paper.balance     (default 500.0)
 *   quantedge.paper.peakEquity  (default 500.0)
 *   quantedge.paper.mode        (default AUTONOMOUS)
 *   quantedge.paper.cron        (default "0 1/15 * * * *")  — 15m cadence
 */
@Slf4j
@Component
public class MarketTickScheduler {

    private final MultiTimeFrameDataBuilder builder;
    private final StrategyOrchestrator orchestrator;
    private final TradeLogRepository ledger;
    private final List<String> symbols;
    private final double balance;
    private final double peakEquity;
    private final RiskParameters riskParams;
    private final String executionMode;

    @Autowired
    public MarketTickScheduler(
            MultiTimeFrameDataBuilder builder,
            StrategyOrchestrator orchestrator, TradeLogRepository ledger,
            @Value("${quantedge.paper.symbols:BTCUSDT,ETHUSDT}") String symbolsCsv,
            @Value("${quantedge.paper.balance:500.0}") double balance,
            @Value("${quantedge.paper.peakEquity:500.0}") double peakEquity,
            RiskParameters riskParams,
            @Value("${quantedge.paper.mode:AUTONOMOUS}") String executionMode) {
        this(builder, orchestrator, ledger, Arrays.asList(symbolsCsv.split(",")),
             balance, peakEquity, riskParams, executionMode);
    }

    // Visible for tests — bypasses @Value parsing.
    MarketTickScheduler(MultiTimeFrameDataBuilder builder,
                        StrategyOrchestrator orchestrator,
                        TradeLogRepository ledger, List<String> symbols,
                        double balance, double peakEquity,
                        RiskParameters riskParams, String executionMode) {
        this.ledger = ledger;
        this.builder = builder;
        this.orchestrator = orchestrator;
        this.symbols = symbols;
        this.balance = balance;
        this.peakEquity = peakEquity;
        this.riskParams = riskParams;
        this.executionMode = executionMode;
    }

    @Scheduled(cron = "${quantedge.paper.cron:0 1/15 * * * *}", zone = "UTC")
    public void onTick() {
        log.info("MarketTickScheduler firing for {}", symbols);
        runOnce();
    }

    /** Exposed for tests and manual admin triggers. */
    public synchronized void runOnce() {
        var cutoff = java.time.Instant.now();
        LocalDate asOf = LocalDate.ofInstant(cutoff, java.time.ZoneOffset.UTC);
        for (String symbol : symbols) {
            String trimmed = symbol.trim();
            if (trimmed.isEmpty()) continue;
            try {
                MultiTimeFrameData data = builder.buildAt(trimmed, cutoff);
                var state = AccountStateTracker.restore(ledger.findByUserIdOrderByCreatedAtDesc(0L),
                    balance, peakEquity, asOf);
                orchestrator.evaluateStrategies(
                    data,
                    state.getCurrentBalance(), state.getPeakEquity(),
                    state.getCurrentExposure(), state.getDailyRealizedLoss(),
                    state.getOpenPositionSymbols(),
                    riskParams,
                    executionMode);
            } catch (Exception e) {
                log.warn("Tick evaluation failed for {}: {}", trimmed, e.getMessage());
            }
        }
    }
}
