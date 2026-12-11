package com.QuantPlatformApplication.QuantPlatformApplication.service.quotes;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.concurrent.TimeUnit;

@Component
class VenueFilters {
    record Rules(BigDecimal tick, BigDecimal minPrice, BigDecimal maxPrice, BigDecimal step,
                 BigDecimal minQty, BigDecimal maxQty, BigDecimal minNotional) {
        double entrySize(double price, double bid, double allocation, double riskSize, double displayed) {
            BigDecimal lots = BigDecimal.valueOf(allocation).divide(BigDecimal.valueOf(price).multiply(step), 0, RoundingMode.DOWN);
            BigDecimal limit = BigDecimal.valueOf(Math.min(riskSize, displayed)).min(maxQty);
            BigDecimal qty = lots.min(limit.divide(step, 0, RoundingMode.DOWN)).multiply(step);
            if (qty.compareTo(minQty) < 0 || qty.multiply(BigDecimal.valueOf(bid)).compareTo(minNotional) < 0) return 0;
            return qty.doubleValue();
        }

        boolean validPrice(double value) {
            BigDecimal price = BigDecimal.valueOf(value);
            return price.compareTo(minPrice) >= 0 && price.compareTo(maxPrice) <= 0;
        }
    }

    static double fillPrice(double quote, BigDecimal tick, boolean buying) {
        BigDecimal slip = BigDecimal.valueOf(QuoteLedger.SLIPPAGE);
        BigDecimal price = BigDecimal.valueOf(quote).multiply(buying ? BigDecimal.ONE.add(slip) : BigDecimal.ONE.subtract(slip));
        return price.divide(tick, 0, buying ? RoundingMode.CEILING : RoundingMode.FLOOR).multiply(tick).doubleValue();
    }

    private record Snapshot(Rules rules, long fetched) {}
    private volatile Snapshot current;
    private final ObjectMapper mapper;

    VenueFilters(ObjectMapper mapper) { this.mapper = mapper; }

    boolean refreshDue() {
        var s = current;
        return s == null || System.nanoTime() - s.fetched >= TimeUnit.HOURS.toNanos(1);
    }

    Rules current() {
        var s = current;
        return s == null || System.nanoTime() - s.fetched >= TimeUnit.HOURS.toNanos(2) ? null : s.rules;
    }

    void update(String json) throws IOException {
        JsonNode symbols = mapper.readTree(json).path("symbols");
        if (!symbols.isArray()) throw new IOException("Missing venue instruments");
        for (var symbol : symbols) {
            if (!BookQuote.SYMBOL.equals(symbol.path("symbol").asText())) continue;
            if (!"TRADING".equals(symbol.path("status").asText()) || !"PERPETUAL".equals(symbol.path("contractType").asText())) break;
            current = null;
            JsonNode price = filter(symbol, "PRICE_FILTER"), lot = filter(symbol, "MARKET_LOT_SIZE");
            Rules r = new Rules(number(price,"tickSize"), number(price,"minPrice"), number(price,"maxPrice"),
                number(lot,"stepSize"), number(lot,"minQty"), number(lot,"maxQty"), number(filter(symbol, "MIN_NOTIONAL"),"notional"));
            current = new Snapshot(r, System.nanoTime());
            return;
        }
        current = new Snapshot(null, System.nanoTime());
    }

    private static JsonNode filter(JsonNode symbol, String name) throws IOException {
        for (var f : symbol.path("filters")) if (name.equals(f.path("filterType").asText())) return f;
        throw new IOException("Missing venue filter " + name);
    }

    private static BigDecimal number(JsonNode filter, String field) throws IOException {
        BigDecimal n = new BigDecimal(filter.path(field).asText());
        if (n.signum() <= 0) throw new IOException("Invalid venue filter " + field);
        return n;
    }
}
