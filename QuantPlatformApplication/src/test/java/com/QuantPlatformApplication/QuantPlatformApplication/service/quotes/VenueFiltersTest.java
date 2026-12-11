package com.QuantPlatformApplication.QuantPlatformApplication.service.quotes;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class VenueFiltersTest {
    static String info(String tick) {
        return """
            {"symbols":[{"symbol":"BTCUSDT","status":"TRADING","contractType":"PERPETUAL","filters":[
             {"filterType":"PRICE_FILTER","minPrice":"0.10","maxPrice":"999999","tickSize":"%s"},
             {"filterType":"MARKET_LOT_SIZE","minQty":"0.001","maxQty":"120","stepSize":"0.001"},
             {"filterType":"MIN_NOTIONAL","notional":"50"}]}]}
            """.formatted(tick);
    }

    @Test void roundsAgainstTheTraderAndRejectsSubminimumOrders() throws Exception {
        var venue = new VenueFilters(new ObjectMapper());
        assertThat(venue.current()).isNull();
        venue.update(info("0.10"));
        var r = venue.current();
        assertThat(VenueFilters.fillPrice(46900.10, r.tick(), true)).isEqualTo(46904.8);
        assertThat(VenueFilters.fillPrice(46900.00, r.tick(), false)).isEqualTo(46895.3);
        assertThat(r.entrySize(46904.8,46900,125,1,2)).isEqualTo(.002);
        assertThat(r.entrySize(46904.8,46900,25,1,2)).isZero();
        assertThat(r.entrySize(46904.8,46900,125,1,.0019)).isZero();
        assertThat(r.entrySize(46904.8,46900,125,.0011,2)).isZero();
        venue.update(info("0.10").replace("TRADING","SETTLING"));
        assertThat(venue.current()).isNull();
    }
}
