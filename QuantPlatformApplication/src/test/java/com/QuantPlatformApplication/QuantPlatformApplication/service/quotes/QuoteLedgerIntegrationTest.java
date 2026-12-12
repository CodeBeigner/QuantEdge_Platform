package com.QuantPlatformApplication.QuantPlatformApplication.service.quotes;

import com.QuantPlatformApplication.QuantPlatformApplication.repository.TradeLogRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties = {"spring.flyway.schemas=quote_fixture", "spring.datasource.hikari.data-source-properties.currentSchema=quote_fixture"})
@Transactional
class QuoteLedgerIntegrationTest {
    @Autowired QuoteLedger ledger;
    @Autowired TradeLogRepository trades;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper mapper;
    @Autowired VenueFilters filters;
    @Autowired QuoteAccount account;

    @org.junit.jupiter.api.BeforeEach void loadVenueRules() throws Exception {
        filters.update(VenueFiltersTest.info("0.01"));
    }

    private BookQuote quote(long seq, double bid, double size) {
        return new BookQuote(seq, System.currentTimeMillis(), bid, size, bid+.01, 4);
    }

    @Test void equityProjectionMatchesTheOrderedLedger() {
        int rows = Integer.getInteger("quote.bench.rows", 12);
        db.update("""
            INSERT INTO trade_logs(user_id,trade_id,symbol,direction,strategy_name,entry_price,stop_loss_price,
                take_profit_price,status,position_size,closed_at,outcome)
            SELECT 0,'risk-fixture-' || n,'BTCUSDT','LONG','fixture',100,99,104,'CLOSED',1,
                '2024-01-01'::timestamptz + n * interval '1 hour',
                jsonb_build_object('realized_pnl', CASE WHEN n % 4 = 0 THEN -1.5 ELSE 0.25 END)
            FROM generate_series(1, ?) n
            """, rows);
        var day = java.time.LocalDate.of(2024,1,2);
        var since = day.atStartOfDay(java.time.ZoneOffset.UTC).toInstant();
        long[] before = new long[5], after = new long[5];
        for (int i=-2;i<5;i++) {
            entityManager.clear();
            long start = System.nanoTime();
            var previous = com.QuantPlatformApplication.QuantPlatformApplication.service.pipeline.AccountStateTracker
                .restore(trades.findByUserIdOrderByCreatedAtDesc(0L),500,500,day);
            long middle = System.nanoTime();
            var current = account.equity(500,500,since);
            long end = System.nanoTime();
            assertThat(current.balance()).isCloseTo(previous.getCurrentBalance(),within(.00001));
            assertThat(current.peak()).isCloseTo(previous.getPeakEquity(),within(.00001));
            assertThat(current.dailyLoss()).isCloseTo(previous.getDailyRealizedLoss(),within(.00001));
            if (i>=0) { before[i]=middle-start; after[i]=end-middle; }
        }
        if (rows>12) {
            java.util.Arrays.sort(before); java.util.Arrays.sort(after);
            System.out.printf("EQUITY_BENCH rows=%d baseline_median_ms=%.3f projection_median_ms=%.3f%n",rows,before[2]/1e6,after[2]/1e6);
        }
    }
    @Autowired jakarta.persistence.EntityManager entityManager;

    @Test void openStopExposureReservesTheDailyLossBudget() {
        db.update("""
            INSERT INTO trade_logs(user_id,trade_id,symbol,direction,strategy_name,entry_price,stop_loss_price,
                take_profit_price,status,position_size) VALUES (0,'r3-open','OTHER','LONG','existing',100,75,175,'OPEN',1)
            """);
        assertThat(ledger.enter(quote(1,100,40)).filled()).isFalse();
    }

    @Test void executableSpreadCostsAndRecoveryShareTheDurablePaperLedger() {
        var fill = ledger.enter(quote(1, 100, 40));
        assertThat(fill.filled()).isTrue();
        trades.flush();
        assertThat(ledger.enter(quote(2, 100, 40)).filled()).isFalse();
        var position = fill.position();
        assertThat(position.getConfidence()).isNull();
        assertThat(position.getExplanation().get("book_imbalance")).isInstanceOf(Number.class);
        assertThat(position.getPositionSize().doubleValue() * position.getEntryPrice().doubleValue()).isBetween(50.0, 125.0);
        assertThat(ledger.exit(quote(3, 101, .001), "STOP").filled()).isFalse();
        // A new process starts disarmed and drains even if new entries are globally paused.
        db.update("UPDATE paper_entry_control SET allow_entries=false WHERE id=1");
        var recovered = new QuoteSession(ledger, mapper, true);
        recovered.recover();
        assertThat(recovered.status().openPosition()).isTrue();
        assertThat(recovered.status().armed()).isFalse();
        recovered.transport(true);
        recovered.receive(QuoteSessionTest.frame(4,System.currentTimeMillis(),20), System.nanoTime());
        trades.flush();
        assertThat(ledger.recover()).isNull();
        var out=trades.findById(position.getId()).orElseThrow().getOutcome();
        double qty = position.getPositionSize().doubleValue();
        double entry = position.getEntryPrice().doubleValue();
        double exit = 100 * (1 - QuoteLedger.SLIPPAGE);
        double net = (exit-entry)*qty - (exit+entry)*qty*QuoteLedger.FEE;
        assertThat(((Number)out.get("realized_pnl")).doubleValue()).isCloseTo(net, within(.00001));
        double planned = ((Number)position.getExplanation().get("planned_loss")).doubleValue();
        assertThat(((Number)out.get("realized_r")).doubleValue()).isCloseTo(net / planned, within(.00001));
        assertThat(ledger.evidence().closed()).isEqualTo(1);
        assertThat(ledger.evidence().wins()).isZero();
        var equity = account.equity(500, 500, java.time.Instant.EPOCH);
        assertThat(equity.balance()).isCloseTo(500 + net, within(.00001));
        assertThat(equity.peak()).isEqualTo(500);
        assertThat(equity.dailyLoss()).isCloseTo(-net, within(.00001));
        assertThat(ledger.enter(quote(5, 100, 40)).filled()).isFalse();
    }
}
