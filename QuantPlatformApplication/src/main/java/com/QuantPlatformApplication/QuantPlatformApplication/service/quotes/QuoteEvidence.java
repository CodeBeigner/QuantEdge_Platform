package com.QuantPlatformApplication.QuantPlatformApplication.service.quotes;

/** Descriptive paper evidence from the latest 100 closed trades on this policy. */
public record QuoteEvidence(int closed, int wins, double netPnl, double sumR) {
    public Double winRate() { return closed == 0 ? null : (double) wins / closed; }

    public double lower95() {
        if (closed == 0) return 0;
        double p = winRate(), z = 1.96, z2 = z*z;
        return (p + z2/(2*closed) - z*Math.sqrt((p*(1-p) + z2/(4*closed))/closed)) / (1+z2/closed);
    }

    @com.fasterxml.jackson.annotation.JsonProperty("nextTargetR")
    public double targetR() {
        if (closed < 50 || sumR <= 0 || netPnl <= 0) return 3;
        double lower = lower95();
        if (lower >= .70) return 4;
        return lower >= .60 ? 3.5 : 3;
    }

    @com.fasterxml.jackson.annotation.JsonProperty public Double winLower95() { return closed == 0 ? null : lower95(); }
}
