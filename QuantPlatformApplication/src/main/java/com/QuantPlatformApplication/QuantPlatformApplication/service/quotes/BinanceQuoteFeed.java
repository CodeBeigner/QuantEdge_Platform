package com.QuantPlatformApplication.QuantPlatformApplication.service.quotes;

import jakarta.annotation.PreDestroy;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import java.net.URI;
import java.net.http.*;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.concurrent.*;

/** Bounded frames and one outstanding demand. A dead or overloaded feed never accumulates queued trade intents. */
@Component
@ConditionalOnProperty(name = "quantedge.paper.quotes-enabled", havingValue = "true")
public class BinanceQuoteFeed {
    private static final URI ENDPOINT = URI.create("wss://fstream.binance.com/public/ws/btcusdt@bookTicker");
    private final QuoteSession session;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(
        Thread.ofPlatform().daemon().name("paper-quote-watchdog").factory());
    private FeedListener active;
    private WebSocket socket;
    private long lastReceipt, retryAt;
    private int failures;
    private boolean closed;

    BinanceQuoteFeed(QuoteSession session) { this.session = session; }

    @EventListener(ApplicationReadyEvent.class)
    void start() { timer.scheduleWithFixedDelay(this::check, 0, 1, TimeUnit.SECONDS); }

    private synchronized void check() {
        if (closed) return;
        long now = System.nanoTime();
        if (active != null) {
            if (now - lastReceipt > TimeUnit.SECONDS.toNanos(12)) disconnect(active);
            return;
        }
        if (retryAt != 0 && now - retryAt < 0) return;
        try {
            session.recover();
            active = new FeedListener();
            var listener = active;
            lastReceipt = now;
            client.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(5)).buildAsync(ENDPOINT, listener)
                .whenComplete((ws, error) -> { if (error != null) disconnect(listener); });
        } catch (RuntimeException unavailable) {
            disconnect(active);
        }
    }

    private synchronized void disconnect(FeedListener listener) {
        if (listener != active) return;
        active = null;
        if (socket != null) socket.abort();
        socket = null;
        session.transport(false);
        retryAt = System.nanoTime() + TimeUnit.SECONDS.toNanos(1L << Math.min(failures++, 5));
    }

    @PreDestroy
    synchronized void stop() {
        closed = true;
        timer.shutdownNow();
        disconnect(active);
        client.shutdownNow();
    }

    private final class FeedListener implements WebSocket.Listener {
        private final StringBuilder frame = new StringBuilder(256);
        private long started;

        public void onOpen(WebSocket ws) {
            synchronized (BinanceQuoteFeed.this) {
                if (closed || this != active) { ws.abort(); return; }
                socket = ws;
                session.transport(true);
                ws.request(1);
            }
        }

        public CompletionStage<?> onText(WebSocket ws, CharSequence text, boolean last) {
            long receipt = System.nanoTime();
            synchronized (BinanceQuoteFeed.this) {
                if (this != active) return null;
                if (frame.length() == 0) started = receipt;
                if (frame.length() + text.length() > 4096) { disconnect(this); return null; }
                frame.append(text);
                if (last) {
                    lastReceipt = receipt;
                    failures = 0;
                    try { session.receive(frame.toString(), started); }
                    catch (RuntimeException failure) { disconnect(this); return null; }
                    frame.setLength(0);
                }
                ws.request(1);
            }
            return null;
        }

        public CompletionStage<?> onPing(WebSocket ws, ByteBuffer payload) {
            ws.request(1);
            return ws.sendPong(payload);
        }
        public CompletionStage<?> onClose(WebSocket ws, int code, String reason) { disconnect(this); return null; }
        public void onError(WebSocket ws, Throwable failure) { disconnect(this); }
    }
}
