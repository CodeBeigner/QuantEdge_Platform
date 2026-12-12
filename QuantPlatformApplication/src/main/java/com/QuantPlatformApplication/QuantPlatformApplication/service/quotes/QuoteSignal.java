package com.QuantPlatformApplication.QuantPlatformApplication.service.quotes;

/** A long-only research hypothesis. Require persistent bid pressure and a subsequent executable quote. */
final class QuoteSignal {
    private final double minimumImbalance;
    QuoteSignal() { this(.65); }
    QuoteSignal(double minimumImbalance) { this.minimumImbalance = minimumImbalance; }

    private long firstEventMs;
    private int streak;
    private boolean pending;

    boolean evaluate(BookQuote quote) {
        if (quote.imbalance() < minimumImbalance || (quote.ask() - quote.bid()) / quote.bid() > 0.0002) {
            reset();
            return false;
        }
        if (pending) {
            reset();
            return true;
        }
        if (streak == 0) firstEventMs = quote.eventMs();
        streak++;
        pending = streak >= 3 && quote.eventMs() - firstEventMs >= 20;
        return false;
    }

    void reset() { streak = 0; pending = false; }
}
