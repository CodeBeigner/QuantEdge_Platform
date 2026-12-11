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
        quote(1, now - 60, 10);
        session.control(true);
        quote(2, now - 50, 10);
        quote(3, now - 35, 10);
        quote(4, now - 20, 10);
        verify(ledger, never()).enter(any());
        when(ledger.enter(any())).thenReturn(new QuoteLedger.Result(null, "Limit rejected", false));
        quote(5, now, 10);
        verify(ledger).enter(any());
        assertThat(session.status().evaluated()).isEqualTo(4);
        assertThat(session.status().lastCommitUs()).isNull();
        assertThat(session.control(false).armed()).isFalse();
        session.control(false);
        verifyNoMoreInteractionsAfterStop(now + 1);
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
        assertThat(session.status().rejected()).isEqualTo(6);
        assertThat(session.status().bid()).isNull();
        session.transport(false);
        assertThatThrownBy(() -> session.control(true)).isInstanceOf(ResponseStatusException.class);
    }
}
