package com.QuantPlatformApplication.QuantPlatformApplication.service.pipeline;

import com.QuantPlatformApplication.QuantPlatformApplication.model.entity.TradeLog;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AccountStateTrackerTest {

    private AccountStateTracker tracker;

    @BeforeEach
    void setUp() {
        tracker = new AccountStateTracker();
        tracker.initialize(500.0);
    }

    @Test
    void initializeSetsBalanceAndPeakEquity() {
        assertEquals(500.0, tracker.getCurrentBalance());
        assertEquals(500.0, tracker.getPeakEquity());
        assertEquals(500.0, tracker.getDayStartBalance());
        assertEquals(0.0, tracker.getDailyRealizedLoss());
    }

    @Test
    void recordWinUpdatesBalanceAndPeakEquity() {
        tracker.recordTradeResult("BTCUSD", 12.50);
        assertEquals(512.50, tracker.getCurrentBalance());
        assertEquals(512.50, tracker.getPeakEquity());
    }

    @Test
    void recordLossUpdatesBalanceAndDailyLoss() {
        tracker.recordTradeResult("BTCUSD", -8.0);
        assertEquals(492.0, tracker.getCurrentBalance());
        assertEquals(500.0, tracker.getPeakEquity()); // peak unchanged
        assertEquals(8.0, tracker.getDailyRealizedLoss());
    }

    @Test
    void peakEquityOnlyIncreasesNeverDecreases() {
        tracker.recordTradeResult("BTCUSD", 20.0);  // equity = 520
        tracker.recordTradeResult("ETHUSD", -10.0);  // equity = 510
        assertEquals(520.0, tracker.getPeakEquity()); // peak stays at 520
        assertEquals(510.0, tracker.getCurrentBalance());
    }

    @Test
    void resetDailyStatsClearsLossAndUpdatesStart() {
        tracker.recordTradeResult("BTCUSD", -15.0);
        assertEquals(15.0, tracker.getDailyRealizedLoss());

        tracker.resetDaily();
        assertEquals(0.0, tracker.getDailyRealizedLoss());
        assertEquals(485.0, tracker.getDayStartBalance());
    }

    @Test
    void restoresPersistedRiskAcrossTicksAndRestarts() {
        var yesterday = java.time.Instant.parse("2025-04-01T10:00:00Z");
        var today = yesterday.plusSeconds(86400);
        var gain = TradeLog.builder().id(1L).status("CLOSED").closedAt(yesterday)
            .outcome(java.util.Map.of("realized_pnl", 40)).build();
        var loss = TradeLog.builder().id(2L).status("CLOSED").closedAt(today)
            .outcome(java.util.Map.of("realized_pnl", -15)).build();
        var open = TradeLog.builder().status("OPEN").symbol("BTCUSDT")
            .positionSize(new java.math.BigDecimal("0.5")).entryPrice(java.math.BigDecimal.TEN).build();
        var state = AccountStateTracker.restore(java.util.List.of(loss, open, gain), 500, 500,
            java.time.LocalDate.parse("2025-04-02"));
        org.junit.jupiter.api.Assertions.assertEquals(525, state.getCurrentBalance());
        org.junit.jupiter.api.Assertions.assertEquals(540, state.getPeakEquity());
        org.junit.jupiter.api.Assertions.assertEquals(15, state.getDailyRealizedLoss());
        org.junit.jupiter.api.Assertions.assertEquals(5, state.getCurrentExposure());
        org.junit.jupiter.api.Assertions.assertTrue(state.getOpenPositionSymbols().contains("BTCUSDT"));
    }
}
