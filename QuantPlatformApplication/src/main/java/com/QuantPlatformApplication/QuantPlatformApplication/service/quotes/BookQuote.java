package com.QuantPlatformApplication.QuantPlatformApplication.service.quotes;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;

record BookQuote(long id, long eventMs, double bid, double bidSize, double ask, double askSize) {
    static final String SYMBOL = "BTCUSDT";
    static final long MAX_AGE_MS = 500;

    static BookQuote parse(ObjectMapper mapper, String message) throws IOException {
        JsonNode data = mapper.readTree(message);
        if (!"bookTicker".equals(data.path("e").asText()) || !SYMBOL.equals(data.path("s").asText())) {
            throw new IOException("Unexpected market stream");
        }
        return new BookQuote(data.path("u").asLong(), data.path("E").asLong(),
            data.path("b").asDouble(), data.path("B").asDouble(),
            data.path("a").asDouble(), data.path("A").asDouble());
    }

    boolean usable(long nowMs) {
        return id > 0 && eventMs > 0 && eventMs <= nowMs + 100 && eventMs >= nowMs - MAX_AGE_MS
            && bid > 0 && ask > bid && bidSize > 0 && askSize > 0
            && Double.isFinite(ask) && Double.isFinite(bidSize + askSize);
    }

    double imbalance() { return (bidSize - askSize) / (bidSize + askSize); }
}
