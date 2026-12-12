package com.QuantPlatformApplication.QuantPlatformApplication.service.quotes;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Prices are bid triggers. Planned loss includes both fees and the modeled executable exit. */
record QuoteRiskPlan(double entry, double stop, double target, double lossPerUnit, double rewardR) {
    static final String VERSION = "quote-r3-v1";
    static final long HOLD_MS = 15 * 60_000;
    static final double MAX_RISK = .0025;

    static QuoteRiskPlan at(double ask, BigDecimal tick, double desiredR) {
        double entry = VenueFilters.fillPrice(ask, tick, true);
        double stop = roundUp(entry * .994, tick);
        double buyCost = entry * (1 + QuoteLedger.FEE);
        double stopProceeds = VenueFilters.fillPrice(stop, tick, false) * (1 - QuoteLedger.FEE);
        double loss = buyCost - stopProceeds;
        double requiredFill = roundUp((buyCost + desiredR * loss) / (1 - QuoteLedger.FEE), tick);
        double target = roundUp(requiredFill / (1 - QuoteLedger.SLIPPAGE), tick);
        double reward = VenueFilters.fillPrice(target, tick, false) * (1 - QuoteLedger.FEE) - buyCost;
        return new QuoteRiskPlan(entry, stop, target, loss, reward / loss);
    }

    private static double roundUp(double price, BigDecimal tick) {
        return BigDecimal.valueOf(price).divide(tick, 0, RoundingMode.CEILING).multiply(tick).doubleValue();
    }

    double size(VenueFilters.Rules rules, BookQuote q, double balance, double exposure, double maxLeverage,
                double riskFraction, double remainingDailyLoss, double remainingDrawdown) {
        double budget = Math.min(balance * Math.min(MAX_RISK, riskFraction), Math.min(remainingDailyLoss, remainingDrawdown));
        double allocation = Math.min(Math.min(150, balance * .25), balance * maxLeverage - exposure);
        if (budget <= 0 || allocation <= 0 || stop >= entry || !rules.validPrice(stop) ||
                !rules.validPrice(entry) || !rules.validPrice(target)) return 0;
        return rules.entrySize(entry, q.bid(), allocation, budget / lossPerUnit, q.askSize());
    }

    static String exitReason(double bid, double stop, double target, long heldMs, long maxHoldMs) {
        if (bid <= stop) return "SL";
        if (bid >= target) return "TP";
        return heldMs >= maxHoldMs ? "TIME" : null;
    }
}
