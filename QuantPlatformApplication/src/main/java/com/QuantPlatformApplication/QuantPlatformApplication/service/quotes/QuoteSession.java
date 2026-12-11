package com.QuantPlatformApplication.QuantPlatformApplication.service.quotes;

import com.QuantPlatformApplication.QuantPlatformApplication.model.entity.TradeLog;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import java.io.IOException;
import java.util.Arrays;

/** One operator, one instrument, one serialized decision stream. Only actionable signals touch the ledger. */
@Service
public class QuoteSession {
    private final QuoteLedger ledger;
    private final ObjectMapper mapper;
    private final boolean enabled;
    private final QuoteSignal signal = new QuoteSignal();
    private final long[] decisionNs = new long[2048];
    private int samples, cursor;
    private long received, rejected, evaluated, fills, lastArrivalLag, lastId, lastEvent, lastActionNs, lastCommitUs;
    private boolean armed, connected, recovered;
    private TradeLog position;
    private String message = "Waiting for market data";
    private BookQuote latest;

    QuoteSession(QuoteLedger ledger, ObjectMapper mapper, @Value("${quantedge.paper.quotes-enabled:false}") boolean enabled) {
        this.ledger = ledger;
        this.mapper = mapper;
        this.enabled = enabled;
    }

    synchronized void recover() {
        if (recovered) return;
        position = ledger.recover();
        recovered = true;
        if (position != null) message = "Recovering open position at next executable bid";
    }

    synchronized void transport(boolean up) {
        connected = up;
        latest = null;
        signal.reset();
        if (!up) message = "Market feed disconnected";
        else if (!armed && position == null) message = "Ready to start when quotes are fresh";
    }

    public synchronized Status control(boolean start) {
        if (start && !armed && position != null)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Wait for the open position to close");
        if (start && (!enabled || !recovered || !connected || latest == null || !latest.usable(System.currentTimeMillis()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A fresh public quote is required to start");
        }
        if (armed != start) {
            armed = start;
            signal.reset();
            message = start ? "Watching for sustained bid pressure" :
                position == null ? "Session stopped" : "Closing position on next executable bid";
        }
        return status();
    }

    synchronized void receive(String raw, long receiptNs) {
        received++;
        BookQuote q;
        try {
            q = BookQuote.parse(mapper, raw);
        } catch (IOException | RuntimeException invalid) {
            reject();
            return;
        }
        if (!q.usable(System.currentTimeMillis()) || q.id() <= lastId || q.eventMs() < lastEvent) {
            reject();
            return;
        }
        if (!connected || !recovered) return;
        if (lastEvent > 0 && q.eventMs() - lastEvent > BookQuote.MAX_AGE_MS) signal.reset();
        lastArrivalLag = System.currentTimeMillis() - q.eventMs();
        latest = q;
        lastId = q.id();
        lastEvent = q.eventMs();
        if (!armed && position == null) return;
        evaluated++;
        String exit = null;
        boolean enter = false;
        if (position != null) {
            if (!armed) exit = "STOP";
            else if (q.bid() <= position.getStopLossPrice().doubleValue()) exit = "SL";
            else if (q.bid() >= position.getTakeProfitPrice().doubleValue()) exit = "TP";
            else if (q.eventMs() >= position.getOpenedAt().toEpochMilli() + 30_000) exit = "TIME";
        } else if (armed && (lastActionNs == 0 || receiptNs - lastActionNs >= 1_000_000_000L)) {
            enter = signal.evaluate(q);
        }
        long decisionAt = System.nanoTime();
        decisionNs[cursor] = decisionAt - receiptNs;
        cursor = (cursor + 1) % decisionNs.length;
        samples = Math.min(samples + 1, decisionNs.length);
        if (!enter && exit == null) return;
        if (exit != null && q.bidSize() < position.getPositionSize().doubleValue()) {
            message = "Waiting for sufficient bid size"; return;
        }
        lastActionNs = decisionAt;
        try {
            var result = enter ? ledger.enter(q) : ledger.exit(q, exit);
            position = result.position();
            message = result.message();
            if (result.filled()) {
                fills++;
                lastCommitUs = (System.nanoTime() - receiptNs) / 1000;
            }
        } catch (RuntimeException failure) {
            // A lost commit acknowledgement makes the outcome ambiguous. Recover from durable state first.
            recovered = false;
            armed = false;
            signal.reset();
            message = "Ledger unavailable; session disarmed";
            throw failure;
        }
    }

    private void reject() {
        rejected++;
        latest = null;
        signal.reset();
    }

    public record Status(boolean enabled, boolean armed, boolean openPosition, String feed, String message,
        long received, long rejected, long evaluated, long fills, Long arrivalLagMs, Long ageMs, Double bid, Double ask, Double imbalance,
        Double p50Us, Double p99Us, Long lastCommitUs) {}

    public synchronized Status status() {
        long now = System.currentTimeMillis();
        long[] sorted = Arrays.copyOf(decisionNs, samples);
        Arrays.sort(sorted);
        boolean fresh = latest != null && latest.usable(now);
        String feed = !enabled ? "Disabled" : !recovered ? "Initializing ledger" : !connected ? "Disconnected" : fresh ? "Receiving" : "Waiting for fresh quotes";
        return new Status(enabled, armed, position != null, feed, message, received, rejected, evaluated, fills, latest == null ? null : lastArrivalLag,
            latest == null ? null : Math.max(0L, now - latest.eventMs()), fresh ? latest.bid() : null,
            fresh ? latest.ask() : null, fresh ? latest.imbalance() : null,
            percentile(sorted, .5), percentile(sorted, .99), lastCommitUs == 0 ? null : lastCommitUs);
    }

    private static Double percentile(long[] sorted, double fraction) {
        if (sorted.length == 0) return null;
        return sorted[(int)Math.ceil(sorted.length * fraction) - 1] / 1000.0;
    }
}
