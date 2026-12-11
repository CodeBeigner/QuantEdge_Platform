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

    @org.junit.jupiter.api.BeforeEach void loadVenueRules() throws Exception {
        filters.update(VenueFiltersTest.info("0.01"));
    }

    private BookQuote quote(long seq, double bid, double size) {
        return new BookQuote(seq, System.currentTimeMillis(), bid, size, bid+.01, 4);
    }

    @Test void executableSpreadCostsAndRecoveryShareTheDurablePaperLedger() {
        var fill = ledger.enter(quote(1, 100, 40));
        assertThat(fill.filled()).isTrue();
        trades.flush();
        assertThat(ledger.enter(quote(2, 100, 40)).filled()).isFalse();
        var position = fill.position();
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
        assertThat(ledger.enter(quote(5, 100, 40)).filled()).isFalse();
    }
}
