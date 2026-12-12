package com.QuantPlatformApplication.QuantPlatformApplication.service.quotes;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class QuoteSessionTest {
    static String frame(long id, long event, double bidSize) {
        return "{\"e\":\"bookTicker\",\"s\":\"BTCUSDT\",\"u\":" + id + ",\"E\":" + event
            + ",\"b\":\"100\",\"a\":\"100.01\",\"B\":" + bidSize + ",\"A\":1}";
    }
    private final QuoteLedger ledger = mock(QuoteLedger.class);
    private final QuoteSession session = new QuoteSession(ledger, new ObjectMapper(), true);

    private void quote(long id, long event, double bidSize) {
        session.receive(frame(id, event, bidSize), System.nanoTime());
    }

    @Test void waitsForFreshDataAndSeparateFillQuote() {
        session.recover();
        session.transport(true);
        assertThatThrownBy(() -> session.control(true)).isInstanceOf(ResponseStatusException.class);
        long now = System.currentTimeMillis();
        warm(now);
        session.control(true);
        quote(5, now - 50, 10);
        quote(6, now - 35, 10);
        quote(7, now - 20, 10);
        verify(ledger, never()).enter(any());
        when(ledger.enter(any())).thenReturn(new QuoteLedger.Result(null, "Limit rejected", false));
        quote(8, now, 10);
        verify(ledger).enter(any());
        assertThat(session.status().evaluated()).isEqualTo(4);
        assertThat(session.status().lastCommitUs()).isNull();
        assertThat(session.control(false).armed()).isFalse();
        session.control(false);
        verifyNoMoreInteractionsAfterStop(now + 1);
    }

    private void warm(long now) {
        long minute = (now - 60) / 60_000 * 60_000;
        for (int i = 0; i < 3; i++) {
            long event = minute - (3 - i) * 60_000;
            String raw = frame(i + 1, event, 10).replace("100.01", (97 + i) + ".01").replace("\"100\"", "\"" + (97 + i) + "\"");
            session.receive(raw, System.nanoTime(), event);
        }
        quote(4, now - 60, 10);
    }

    @Test void stopStillExitsAfterAnUndersizedBidRebounds() {
        session.recover();
        session.transport(true);
        long now = System.currentTimeMillis();
        warm(now);
        session.control(true);
        var position = com.QuantPlatformApplication.QuantPlatformApplication.model.entity.TradeLog.builder()
            .stopLossPrice(java.math.BigDecimal.valueOf(99)).takeProfitPrice(java.math.BigDecimal.valueOf(104))
            .positionSize(java.math.BigDecimal.ONE).explanation(java.util.Map.of("entry_event_ms", now)).build();
        when(ledger.enter(any())).thenReturn(new QuoteLedger.Result(position,"buy",true));
        quote(5,now-50,10); quote(6,now-35,10); quote(7,now-20,10); quote(8,now,10);
        session.receive(frame(9,now+1,.1).replace("\"100\"", "\"98\""), System.nanoTime());
        verify(ledger,never()).exit(any(),anyString());
        when(ledger.exit(any(),eq("SL"))).thenReturn(new QuoteLedger.Result(null,"sell",true));
        quote(10,now+2,10);
        verify(ledger).exit(any(),eq("SL"));
        assertThat(session.status().openPosition()).isFalse();
    }

    private void verifyNoMoreInteractionsAfterStop(long event) {
        for (int i=0; i<8; i++) quote(10+i, event+i, 12);
        verify(ledger, times(1)).enter(any());
    }

    @Test void rejectsReplaysMalformedCrossedNonfiniteAndOldEvents() {
        session.recover();
        session.transport(true);
        long now = System.currentTimeMillis();
        quote(10, now, 10);
        quote(10, now, 10);
        quote(11, now-1000, 10);
        quote(12, now+10_000, 10);
        session.receive("{}", System.nanoTime());
        session.receive(frame(13,now,10).replace("100.01","99"), System.nanoTime());
        session.receive(frame(14,now,10).replace("\"100\"", "\"NaN\""), System.nanoTime());
        session.receive(frame(15,now,10).replace("\"b\":\"100\"", "\"b\":true"), System.nanoTime());
        session.receive(frame(16,now,10).replace("\"u\":16", "\"u\":16.9"), System.nanoTime());
        var status = session.status();
        assertThat(status.rejected()).isEqualTo(8);
        assertThat(status.invalid()).isEqualTo(5);
        assertThat(status.stale()).isEqualTo(1);
        assertThat(status.future()).isEqualTo(1);
        assertThat(status.outOfOrder()).isEqualTo(1);
        assertThat(session.status().bid()).isNull();
        session.transport(false);
        assertThatThrownBy(() -> session.control(true)).isInstanceOf(ResponseStatusException.class);
    }
}
