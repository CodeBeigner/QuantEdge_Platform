package com.QuantPlatformApplication.QuantPlatformApplication.service.quotes;

/** Entry context uses only completed, consecutive UTC minutes. Keep warming while disarmed. */
final class QuoteTrend {
    private long minute = -1;
    private double lastMid, older, previous, latest;

    void observe(BookQuote quote) {
        long next = quote.eventMs() / 60_000;
        if (next != minute) {
            if (next == minute + 1) {
                older = previous;
                previous = latest;
                latest = lastMid;
            } else {
                older = previous = latest = 0;
            }
            minute = next;
        }
        lastMid = (quote.ask() + quote.bid()) * .5;
    }

    boolean rising() {
        return older > 0 && previous > older && latest > previous && latest >= older * 1.0012;
    }

    void reset() { minute = -1; older = previous = latest = lastMid = 0; }
}
