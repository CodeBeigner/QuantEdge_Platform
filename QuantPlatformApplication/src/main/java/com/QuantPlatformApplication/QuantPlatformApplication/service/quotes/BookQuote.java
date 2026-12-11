package com.QuantPlatformApplication.QuantPlatformApplication.service.quotes;

import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.core.JsonParser;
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
                    case "u" -> id = integer(in);
                    case "E" -> event = integer(in);
                    case "b" -> bid = decimal(in);
                    case "B" -> bidSize = decimal(in);
                    case "a" -> ask = decimal(in);
                    case "A" -> askSize = decimal(in);
                    default -> in.skipChildren();
                }
            }
            if (!book || !symbol || in.currentToken() != JsonToken.END_OBJECT || in.nextToken() != null)
                throw new IOException("Unexpected market stream");
            return new BookQuote(id, event, bid, bidSize, ask, askSize);
        }
    }

    private static long integer(JsonParser parser) throws IOException {
        if (parser.hasToken(JsonToken.VALUE_NUMBER_INT)) return parser.getLongValue();
        if (parser.hasToken(JsonToken.VALUE_STRING)) return Long.parseLong(parser.getText());
        throw new IOException("Invalid quote identifier or timestamp");
    }

    private static double decimal(JsonParser parser) throws IOException {
        if (parser.currentToken().isNumeric() || parser.hasToken(JsonToken.VALUE_STRING))
            return parser.getValueAsDouble();
        throw new IOException("Invalid quote price or size");
    }

    boolean usable(long nowMs) {
        return validBook() && eventMs <= nowMs + 100 && eventMs >= nowMs - MAX_AGE_MS;
    }

    boolean validBook() {
        return id > 0 && eventMs > 0 && bid > 0 && ask > bid && bidSize > 0 && askSize > 0
            && Double.isFinite(ask) && Double.isFinite(bidSize + askSize);
    }

    double imbalance() { return (bidSize - askSize) / (bidSize + askSize); }
}
