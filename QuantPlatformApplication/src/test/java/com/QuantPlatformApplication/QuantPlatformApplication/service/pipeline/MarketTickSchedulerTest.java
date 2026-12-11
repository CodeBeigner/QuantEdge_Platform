package com.QuantPlatformApplication.QuantPlatformApplication.service.pipeline;

import com.QuantPlatformApplication.QuantPlatformApplication.engine.model.MultiTimeFrameData;
import com.QuantPlatformApplication.QuantPlatformApplication.service.paper.PaperRiskPolicy;
import com.QuantPlatformApplication.QuantPlatformApplication.model.entity.RiskConfig;
import com.QuantPlatformApplication.QuantPlatformApplication.service.StrategyOrchestrator;
import org.junit.jupiter.api.Test;

import com.QuantPlatformApplication.QuantPlatformApplication.repository.TradeLogRepository;
import java.util.List;
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MarketTickSchedulerTest {

    private final PaperRiskPolicy policy = mock(PaperRiskPolicy.class);

    @org.junit.jupiter.api.BeforeEach
    void setupPolicy() {
        when(policy.current()).thenReturn(RiskConfig.builder().executionMode("HUMAN_IN_LOOP")
            .maxConcurrentPositions(2).build());
    }

    @Test
    void runOnce_buildsDataAndEvaluatesForEachSymbol() {
        MultiTimeFrameDataBuilder builder = mock(MultiTimeFrameDataBuilder.class);
        StrategyOrchestrator orchestrator = mock(StrategyOrchestrator.class);
        MultiTimeFrameData data = MultiTimeFrameData.builder().symbol("BTCUSDT").currentPrice(42000).build();
        when(builder.buildAt(anyString(), any())).thenReturn(data);

        MarketTickScheduler scheduler = new MarketTickScheduler(
            builder, orchestrator, mock(TradeLogRepository.class), List.of("BTCUSDT", "ETHUSDT"),
            500.0, 500.0, policy);

        scheduler.runOnce();

        verify(builder).buildAt(eq("BTCUSDT"), any());
        verify(builder).buildAt(eq("ETHUSDT"), any());
        verify(orchestrator, times(2)).evaluateStrategies(
            any(), anyDouble(), anyDouble(), anyDouble(), anyDouble(), any(Set.class), org.mockito.ArgumentMatchers.argThat(p -> p.getMaxConcurrentPositions() == 2), eq("HUMAN_IN_LOOP"));
    }

    @Test
    void runOnce_continuesOnPerSymbolFailure() {
        MultiTimeFrameDataBuilder builder = mock(MultiTimeFrameDataBuilder.class);
        StrategyOrchestrator orchestrator = mock(StrategyOrchestrator.class);
        when(builder.buildAt(eq("BTCUSDT"), any())).thenThrow(new RuntimeException("db down"));
        when(builder.buildAt(eq("ETHUSDT"), any())).thenReturn(
            MultiTimeFrameData.builder().symbol("ETHUSDT").currentPrice(2500).build());

        MarketTickScheduler scheduler = new MarketTickScheduler(
            builder, orchestrator, mock(TradeLogRepository.class), List.of("BTCUSDT", "ETHUSDT"),
            500.0, 500.0, policy);

        scheduler.runOnce(); // must not throw

        verify(orchestrator, times(1)).evaluateStrategies(
            any(), anyDouble(), anyDouble(), anyDouble(), anyDouble(), any(Set.class), org.mockito.ArgumentMatchers.argThat(p -> p.getMaxConcurrentPositions() == 2), eq("HUMAN_IN_LOOP"));
    }
}
