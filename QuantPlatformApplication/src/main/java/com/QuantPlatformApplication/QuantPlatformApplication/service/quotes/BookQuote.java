package com.QuantPlatformApplication.QuantPlatformApplication.service.quotes;

import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;

record BookQuote(long id, long eventMs, double bid, double bidSize, double ask, double askSize) {
    static final String SYMBOL = "BTCUSDT";
    static final long MAX_AGE_MS = 500;

    static BookQuote parse(ObjectMapper mapper, String message) throws IOException {
        try (var in = mapper.getFactory().createParser(message)) {
            if (in.nextToken() != JsonToken.START_OBJECT) throw new IOException("Expected quote object");
            long id = 0, event = 0;
            double bid = 0, bidSize = 0, ask = 0, askSize = 0;
            boolean book = false, symbol = false;
            while (in.nextToken() == JsonToken.FIELD_NAME) {
                String field = in.currentName();
                in.nextToken();
                switch (field) {
                    case "e" -> book = "bookTicker".equals(in.getValueAsString());
                    case "s" -> symbol = SYMBOL.equals(in.getValueAsString());
                    case "u" -> id = in.getValueAsLong();
                    case "E" -> event = in.getValueAsLong();
                    case "b" -> bid = in.getValueAsDouble();
                    case "B" -> bidSize = in.getValueAsDouble();
                    case "a" -> ask = in.getValueAsDouble();
                    case "A" -> askSize = in.getValueAsDouble();
                    default -> in.skipChildren();
                }
            }
            if (!book || !symbol || in.currentToken() != JsonToken.END_OBJECT || in.nextToken() != null)
                throw new IOException("Unexpected market stream");
            return new BookQuote(id, event, bid, bidSize, ask, askSize);
        }
    }

    boolean usable(long nowMs) {
        return id > 0 && eventMs > 0 && eventMs <= nowMs + 100 && eventMs >= nowMs - MAX_AGE_MS
            && bid > 0 && ask > bid && bidSize > 0 && askSize > 0
            && Double.isFinite(ask) && Double.isFinite(bidSize + askSize);
    }

    double imbalance() { return (bidSize - askSize) / (bidSize + askSize); }
}
