package com.QuantPlatformApplication.QuantPlatformApplication.service.quotes;

import com.QuantPlatformApplication.QuantPlatformApplication.engine.model.*;
import com.QuantPlatformApplication.QuantPlatformApplication.model.entity.TradeLog;
import com.QuantPlatformApplication.QuantPlatformApplication.repository.TradeLogRepository;
import com.QuantPlatformApplication.QuantPlatformApplication.service.paper.*;
import java.util.Set;
import java.util.HashSet;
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
    private final QuoteAccount account;
    private final PaperRiskPolicy policy;
    private final PaperTradePersister persister;
    private final TradeRiskEngine risk;
    private final double startingBalance, startingPeak;

    QuoteLedger(TradeLogRepository trades, PaperRiskPolicy policy, PaperTradePersister persister, TradeRiskEngine risk, VenueFilters filters, QuoteAccount account,
                @Value("${quantedge.paper.balance:500}") double balance,
                @Value("${quantedge.paper.peakEquity:500}") double peak) {
        this.trades = trades;
        this.policy = policy;
        this.persister = persister;
        this.risk = risk;
        this.filters = filters;
        this.account = account;
        startingBalance = balance;
        startingPeak = peak;
    }

    record Result(TradeLog position, String message, boolean filled) {}

    QuoteEvidence evidence() { return account.evidence(); }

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
        if (trades.existsByUserIdAndStrategyNameAndClosedAtAfter(0L, STRATEGY, Instant.now().minusSeconds(30)))
            return new Result(null, "Position cooldown active", false);
        var open = trades.findByUserIdAndStatusOrderByCreatedAtDesc(0L, "OPEN");
        double exposure = 0, reservedRisk = 0;
        Set<String> symbols = new HashSet<>();
        for (var trade : open) {
            if (STRATEGY.equals(trade.getStrategyName())) return new Result(trade, "Position already open", false);
            exposure += trade.getEntryPrice().multiply(trade.getPositionSize()).doubleValue();
            double price = trade.getEntryPrice().doubleValue(), stop = trade.getStopLossPrice().doubleValue();
            double riskPerUnit = Math.abs(price - stop) + 2 * Math.max(price, stop) * (FEE + SLIPPAGE);
            reservedRisk += trade.getPositionSize().doubleValue() * riskPerUnit;
            symbols.add(trade.getSymbol());
        }
        var equity = account.equity(startingBalance, startingPeak, LocalDate.now(ZoneOffset.UTC).atStartOfDay().toInstant(ZoneOffset.UTC));
        var params = PaperRiskPolicy.parameters(config);
        var evidence = account.evidence();
        double targetR = Math.max(params.getMinRiskRewardRatio(), evidence.targetR());
        var plan = QuoteRiskPlan.at(q.ask(), rules.tick(), targetR);
        double size = plan.size(rules, q, equity.balance(), exposure, params.getMaxEffectiveLeverage(), params.getRiskPerTradePct(),
            equity.peak() * params.getDailyLossHaltPct() - equity.dailyLoss() - reservedRisk,
            equity.balance() - equity.peak() * (1 - params.getMaxDrawdownPct()) - reservedRisk);
        if (size <= 0) return new Result(null, "Venue minimum or remaining risk budget blocks entry", false);
        var signal = TradeSignal.builder().symbol(BookQuote.SYMBOL).action(Action.BUY).entryPrice(plan.entry())
            .stopLossPrice(plan.stop()).takeProfitPrice(plan.target()).confidence(evidence.lower95()).strategyName(STRATEGY)
            .biasExplanation("Three rising completed minute closes").triggerExplanation("Persistent top-of-book bid imbalance").build();
        var approval = risk.evaluate(signal.toTradeRequest(), equity.balance(), equity.peak(), exposure,
            equity.dailyLoss(), symbols, params, size);
        if (!approval.isApproved()) return new Result(null, String.join("; ", approval.getRejectionReasons()), false);
        if (!q.usable(System.currentTimeMillis())) return new Result(null, "Quote expired", false);
        var bounded = RiskCheckResult.approve(size, size * plan.lossPerUnit(), approval.getEffectiveLeverage(), 1);
        var id = persister.persist(signal, bounded, Double.NaN);
        var trade = trades.findById(id).orElseThrow();
        if (evidence.closed() < 50) {
            trade.setConfidence(null);
            trade.getExplanation().put("confidence", null);
        }
        trade.getExplanation().put("confidence_basis", "Lower 95% bound on recent net win rate");
        trade.getExplanation().put("book_imbalance", q.imbalance());
        trade.getExplanation().put("quote_policy", QuoteRiskPlan.VERSION);
        trade.getExplanation().put("planned_r", plan.rewardR());
        trade.getExplanation().put("planned_loss", size * plan.lossPerUnit());
        trade.getExplanation().put("evidence_trades", evidence.closed());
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
        var outcome = new java.util.HashMap<String,Object>(Map.of("outcome", reason, "exit_price", exit, "exit_quote_id", q.id(),
            "exit_event_ms", q.eventMs(), "gross_pnl", gross, "fees", fees, "realized_pnl", gross - fees));
        if (open.getExplanation().get("planned_loss") instanceof Number planned && planned.doubleValue() > 0)
            outcome.put("realized_r", (gross - fees) / planned.doubleValue());
        open.setOutcome(outcome);
        open.setStatus("CLOSED");
        open.setClosedAt(Instant.now());
        return new Result(null, "Paper sell filled · " + reason, true);
    }
}
