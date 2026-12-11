package com.QuantPlatformApplication.QuantPlatformApplication.service.quotes;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class QuoteRiskPlanTest {
    private final VenueFilters.Rules rules = new VenueFilters.Rules(new BigDecimal("0.1"), BigDecimal.ONE,
        new BigDecimal("999999"), new BigDecimal(".001"), new BigDecimal(".001"), BigDecimal.TEN, new BigDecimal("50"));
    private final BookQuote quote = new BookQuote(1, 1, 46900, 2, 46900.1, 1);

    @Test void terminalBidAndRoundedFillsPayAtLeastThreeNetRiskUnits() {
        for (double desired : new double[]{3, 3.5, 4, 5}) {
            var p = QuoteRiskPlan.at(quote.ask(), rules.tick(), desired);
            double netSell = VenueFilters.fillPrice(p.target(), rules.tick(), false) * (1 - QuoteLedger.FEE);
            assertThat((netSell - p.entry() * (1 + QuoteLedger.FEE)) / p.lossPerUnit()).isGreaterThanOrEqualTo(desired);
            double size = p.size(rules,quote,500,0,5,.01,25,75);
            assertThat(size).isEqualTo(.002);
            assertThat(size * p.lossPerUnit()).isLessThanOrEqualTo(1.25);
            assertThat(p.size(rules,quote,500,0,5,.00001,25,75)).isZero();
            assertThat(p.size(rules,quote,500,0,5,.01,.10,75)).isZero();
            assertThat(p.size(rules,quote,500,0,5,.01,25,.05)).isZero();
            assertThat(p.size(rules,quote,500,480,1,.01,25,75)).isZero();
        }
    }

    @Test void escalationRequiresEnoughNetWinsAndPositiveDollarAndRiskReturns() {
        assertThat(new QuoteEvidence(49,49,1,1).targetR()).isEqualTo(3);
        assertThat(new QuoteEvidence(100,60,1,1).targetR()).isEqualTo(3);
        assertThat(new QuoteEvidence(100,72,1,1).targetR()).isEqualTo(3.5);
        assertThat(new QuoteEvidence(100,85,1,1).targetR()).isEqualTo(4);
        assertThat(new QuoteEvidence(100,90,-2,1).targetR()).isEqualTo(3);
        assertThat(new QuoteEvidence(100,90,1,-2).targetR()).isEqualTo(3);
    }

    @Test void gapsAndIncompleteMinutesCannotQualifyAnEntry() {
        var trend = new QuoteTrend();
        for (int minute=0; minute<4; minute++) {
            assertThat(trend.rising()).isFalse();
            trend.observe(new BookQuote(minute+1, minute*60_000L,100+minute,8,100.01+minute,1));
        }
        assertThat(trend.rising()).isTrue();
        trend.observe(new BookQuote(5,600_000,120,4,120.01,1));
        assertThat(trend.rising()).isFalse();
    }
}
