package com.QuantPlatformApplication.QuantPlatformApplication.service.pipeline;

import com.QuantPlatformApplication.QuantPlatformApplication.client.BinanceHistoricalClient;
import com.QuantPlatformApplication.QuantPlatformApplication.controller.MultiTimeFrameBacktestController;
import com.QuantPlatformApplication.QuantPlatformApplication.engine.data.CandleSource;
import com.QuantPlatformApplication.QuantPlatformApplication.engine.model.Candle;
import com.QuantPlatformApplication.QuantPlatformApplication.engine.model.TimeFrame;
import com.QuantPlatformApplication.QuantPlatformApplication.service.MultiTimeFrameBacktestService;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class BacktestWindowTest {
    private final CandleSource cache = mock(CandleSource.class);
    private final BinanceHistoricalClient market = mock(BinanceHistoricalClient.class);
    private final MultiTimeFrameBacktestService engine = mock(MultiTimeFrameBacktestService.class);
    private final MockMvc http = MockMvcBuilders.standaloneSetup(new MultiTimeFrameBacktestController(engine, cache, market)).build();

    @Test
    void blankStartUsesTheDocumentedDefaultAndPartialHistoryCannotProduceMetrics() throws Exception {
        var partial = List.of(new Candle(Instant.parse("2024-01-01T00:00:00Z"), 1, 1, 1, 1, 1, TimeFrame.M15));
        when(cache.fetch(anyString(), anyString(), any(), any())).thenReturn(partial);
        when(market.fetchCandles(anyString(), anyString(), any(Instant.class), any(Instant.class))).thenReturn(partial);
        http.perform(post("/api/v1/backtests/multi-tf").contentType(MediaType.APPLICATION_JSON)
            .content("{\"startDate\":\"\",\"endDate\":\"2024-04-01\"}")).andExpect(status().isUnprocessableEntity());
        verify(cache).fetch("BTCUSDT", "15m", LocalDate.parse("2024-01-01"), LocalDate.parse("2024-04-01"));
        verifyNoInteractions(engine);
    }

    @Test
    void badDatesAndCapitalAreRejectedBeforeFetchingMarketData() throws Exception {
        for (String body : List.of("{\"endDate\":\"bad-date\"}", "{\"initialCapital\":0}",
                "{\"startDate\":\"2024-01-02\",\"endDate\":\"2024-01-01\"}")) {
            http.perform(post("/api/v1/backtests/multi-tf").contentType(MediaType.APPLICATION_JSON)
                .content(body)).andExpect(status().isBadRequest());
        }
        verifyNoInteractions(cache, market, engine);
    }
}
