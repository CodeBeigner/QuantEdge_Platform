package com.QuantPlatformApplication.QuantPlatformApplication.service.quotes;

import com.QuantPlatformApplication.QuantPlatformApplication.engine.model.*;
import com.QuantPlatformApplication.QuantPlatformApplication.model.entity.TradeLog;
import com.QuantPlatformApplication.QuantPlatformApplication.repository.TradeLogRepository;
import com.QuantPlatformApplication.QuantPlatformApplication.service.paper.*;
import com.QuantPlatformApplication.QuantPlatformApplication.service.pipeline.AccountStateTracker;
import com.QuantPlatformApplication.QuantPlatformApplication.service.risk.TradeRiskEngine;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.Map;

@Service
public class QuoteLedger {
    public static final String STRATEGY = "Book pressure (experimental)";
    static final double SLIPPAGE = .0001;
    static final double FEE = .0005;
    private final TradeLogRepository trades;
    private final VenueFilters filters;
    private final PaperRiskPolicy policy;
    private final PaperTradePersister persister;
    private final TradeRiskEngine risk;
    private final double startingBalance, startingPeak;

    QuoteLedger(TradeLogRepository trades, PaperRiskPolicy policy, PaperTradePersister persister, TradeRiskEngine risk, VenueFilters filters,
                @Value("${quantedge.paper.balance:500}") double balance,
                @Value("${quantedge.paper.peakEquity:500}") double peak) {
        this.trades = trades;
        this.policy = policy;
        this.persister = persister;
        this.risk = risk;
        this.filters = filters;
        startingBalance = balance;
        startingPeak = peak;
    }

    record Result(TradeLog position, String message, boolean filled) {}

    TradeLog recover() {
        return trades.findByUserIdAndSymbolAndStatus(0L, BookQuote.SYMBOL, "OPEN").stream()
            .filter(t -> STRATEGY.equals(t.getStrategyName())).findFirst().orElse(null);
    }

    @Transactional
    public Result enter(BookQuote q) {
        var rules = filters.current();
        if (rules == null) return new Result(null, "Waiting for current venue trading rules", false);
        if (!trades.lockPaperEntryPermission()) return new Result(null, "Workspace entries paused", false);
        var config = policy.current();
        if (!"AUTONOMOUS".equals(config.getExecutionMode())) return new Result(null, "Workspace routing is alerts only", false);
        var history = trades.findByUserIdOrderByCreatedAtDesc(0L);
        if (history.stream().anyMatch(t -> STRATEGY.equals(t.getStrategyName()) &&
            (t.getClosedAt() == null || t.getClosedAt().isAfter(Instant.now().minusSeconds(30))))) {
            return new Result(recover(), "Position or cooldown active", false);
        }
        var state = AccountStateTracker.restore(history, startingBalance, startingPeak, LocalDate.now(ZoneOffset.UTC));
        double entry = VenueFilters.fillPrice(q.ask(), rules.tick(), true);
        if (!rules.validPrice(entry)) return new Result(null, "Outside venue price limits", false);
        var signal = TradeSignal.builder().symbol(BookQuote.SYMBOL).action(Action.BUY).entryPrice(entry)
            .stopLossPrice(entry * .99).takeProfitPrice(entry * 1.02).confidence(q.imbalance()).strategyName(STRATEGY)
            .biasExplanation("Displayed bid size exceeds ask size").triggerExplanation("Persistent top-of-book imbalance")
            .build();
        var approval = risk.evaluate(signal.toTradeRequest(), state.getCurrentBalance(), state.getPeakEquity(),
            state.getCurrentExposure(), state.getDailyRealizedLoss(), state.getOpenPositionSymbols(), PaperRiskPolicy.parameters(config));
        if (!approval.isApproved()) return new Result(null, String.join("; ", approval.getRejectionReasons()), false);
        double allocation = Math.min(150, state.getCurrentBalance() * .25);
        double size = rules.entrySize(entry, q.bid(), allocation, approval.getPositionSize(), q.askSize());
        if (size <= 0) return new Result(null, "Insufficient size for venue minimum or risk limit", false);
        if (!q.usable(System.currentTimeMillis())) return new Result(null, "Quote expired", false);
        var bounded = RiskCheckResult.approve(size, size * (entry - signal.getStopLossPrice()),
            (state.getCurrentExposure() + size * entry) / state.getCurrentBalance(), 1);
        var id = persister.persist(signal, bounded, Double.NaN);
        var trade = trades.findById(id).orElseThrow();
        trade.getExplanation().put("entry_quote_id", q.id());
        trade.getExplanation().put("entry_event_ms", q.eventMs());
        trade.getExplanation().put("venue_tick", rules.tick().toPlainString());
        trade.getExplanation().put("venue_step", rules.step().toPlainString());
        trade.getExplanation().put("venue_min_notional", rules.minNotional().toPlainString());
        return new Result(trade, "Paper buy filled", true);
    }

    @Transactional
    public Result exit(BookQuote q, String reason) {
        trades.lockPaperEntryPermission();  // Pausing entries must still permit liquidation.
        var open = recover();
        if (open == null) return new Result(null, "Position already closed", false);
        Object entryId = open.getExplanation().get("entry_quote_id");
        if (entryId instanceof Number id && q.id() <= id.longValue())
            return new Result(open, "Waiting for a quote after entry", false);
        double size = open.getPositionSize().doubleValue();
        if (!q.usable(System.currentTimeMillis()) || q.bidSize() < size) return new Result(open, "Waiting for executable bid", false);
        var rules = filters.current();
        var tick = rules == null ? new java.math.BigDecimal(open.getExplanation().get("venue_tick").toString()) : rules.tick();
        double exit = VenueFilters.fillPrice(q.bid(), tick, false);
        double entry = open.getEntryPrice().doubleValue();
        double gross = (exit - entry) * size;
        double fees = (exit + entry) * size * FEE;
        open.setOutcome(Map.of("outcome", reason, "exit_price", exit, "exit_quote_id", q.id(),
            "exit_event_ms", q.eventMs(), "gross_pnl", gross, "fees", fees, "realized_pnl", gross - fees));
        open.setStatus("CLOSED");
        open.setClosedAt(Instant.now());
        return new Result(null, "Paper sell filled · " + reason, true);
    }
}
