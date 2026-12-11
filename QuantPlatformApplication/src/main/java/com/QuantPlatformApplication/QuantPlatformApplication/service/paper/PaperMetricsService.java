package com.QuantPlatformApplication.QuantPlatformApplication.service.paper;

import com.QuantPlatformApplication.QuantPlatformApplication.model.entity.TradeLog;
import com.QuantPlatformApplication.QuantPlatformApplication.repository.TradeLogRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;

@Service
public class PaperMetricsService {
    private final TradeLogRepository ledger;
    private final double startingBalance;

    public PaperMetricsService(TradeLogRepository ledger,
                               @Value("${quantedge.paper.balance:500.0}") double startingBalance) {
        this.ledger = ledger;
        this.startingBalance = startingBalance;
    }

    public Metrics computeRolling(int windowDays) {
        return computeRolling(windowDays, Instant.now());
    }

    Metrics computeRolling(int windowDays, Instant now) {
        if (windowDays < 1 || windowDays > 365) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "windowDays must be between 1 and 365");
        }
        Instant since = now.minus(windowDays, ChronoUnit.DAYS);
        var rows = ledger.findByUserIdOrderByCreatedAtDesc(0L);
        Instant first = rows.stream()
            .map(t -> t.getOpenedAt() != null ? t.getOpenedAt() : t.getClosedAt())
            .filter(t -> t != null && !t.isAfter(now)).min(Comparator.naturalOrder()).orElse(now);
        Instant start = first.isAfter(since) ? first : since;
        int observedDays = (int) Duration.between(start, now).toDays();
        var closed = rows.stream().filter(t -> "CLOSED".equals(t.getStatus()))
            .filter(t -> t.getClosedAt() != null && !t.getClosedAt().isAfter(now))
            .sorted(Comparator.comparing(TradeLog::getClosedAt).thenComparing(TradeLog::getTradeId)).toList();

        double equity = startingBalance, peak = equity, maxDrawdown = 0, total = 0;
        int count = 0, wins = 0, missing = 0;
        LocalDate firstFullDay = LocalDate.ofInstant(start, ZoneOffset.UTC);
        if (firstFullDay.atStartOfDay(ZoneOffset.UTC).toInstant().isBefore(start)) {
            firstFullDay = firstFullDay.plusDays(1);
        }
        double startOfDayEquity = startingBalance;
        Map<LocalDate, Double> dailyPnl = new HashMap<>();
        for (TradeLog trade : closed) {
            Object value = trade.getOutcome() == null ? null : trade.getOutcome().get("realized_pnl");
            if (!(value instanceof Number number) || !Double.isFinite(number.doubleValue())) {
                missing++;
                continue;
            }
            double pnl = number.doubleValue();
            LocalDate day = LocalDate.ofInstant(trade.getClosedAt(), ZoneOffset.UTC);
            if (day.isBefore(firstFullDay)) startOfDayEquity += pnl;
            else dailyPnl.merge(day, pnl, Double::sum);
            equity += pnl;
            if (trade.getClosedAt().isBefore(since)) {
                peak = equity;
                continue;
            }
            count++;
            if (pnl > 0) wins++;
            total += pnl;
            peak = Math.max(peak, equity);
            if (peak > 0) maxDrawdown = Math.max(maxDrawdown, (peak - equity) / peak);
        }

        Double sharpe = missing == 0 ? dailySharpe(firstFullDay, LocalDate.ofInstant(now, ZoneOffset.UTC),
            startOfDayEquity, dailyPnl) : null;
        return new Metrics(count, count > 0 ? wins / (double) count : null, sharpe,
            count > 0 && missing == 0 && peak > 0 ? maxDrawdown : null, total, wins, windowDays, observedDays, missing);
    }

    private static Double dailySharpe(LocalDate day, LocalDate today, double equity, Map<LocalDate, Double> pnl) {
        int days = 0;
        double mean = 0, sumSquaredDeviations = 0;
        for (; day.isBefore(today); day = day.plusDays(1)) {
            if (equity <= 0) return null;
            double change = pnl.getOrDefault(day, 0.0);
            double dailyReturn = change / equity;
            equity += change;
            double delta = dailyReturn - mean;
            mean += delta / ++days;
            sumSquaredDeviations += delta * (dailyReturn - mean);
        }
        return days >= 2 && sumSquaredDeviations > 0
            ? mean / Math.sqrt(sumSquaredDeviations / (days - 1)) * Math.sqrt(365) : null;
    }

    public Gate gateStatus(Metrics m) {
        boolean sharpe = m.sharpe() != null && m.sharpe() > 1.5;
        boolean drawdown = m.maxDrawdownPct() != null && m.maxDrawdownPct() < 0.15;
        boolean winRate = m.winRate() != null && m.winRate() >= 0.55 && m.winRate() <= 0.65;
        boolean trades = m.tradeCount() > 50;
        boolean window = m.observedDays() >= 28;
        boolean all = sharpe && drawdown && winRate && trades && window && m.missingPnlCount() == 0;
        return new Gate(sharpe, drawdown, winRate, trades, window, all);
    }

    public record Metrics(int tradeCount, Double winRate, Double sharpe, Double maxDrawdownPct,
                          double totalPnl, int winningTrades, int windowDays, int observedDays, int missingPnlCount) {}
    public record Gate(boolean sharpePass, boolean drawdownPass, boolean winRatePass, boolean tradeCountPass,
                       boolean windowPass, boolean allPass) {}
}
