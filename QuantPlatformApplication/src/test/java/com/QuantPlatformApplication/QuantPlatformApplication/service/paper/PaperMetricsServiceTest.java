package com.QuantPlatformApplication.QuantPlatformApplication.service.paper;

import com.QuantPlatformApplication.QuantPlatformApplication.model.entity.TradeLog;
import com.QuantPlatformApplication.QuantPlatformApplication.repository.TradeLogRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PaperMetricsServiceTest {

    private TradeLog closed(String tid, String direction, double entry, double exit, double size) {
        double pnl = "LONG".equals(direction)
            ? (exit - entry) * size
            : (entry - exit) * size;
        return TradeLog.builder()
            .tradeId(tid).userId(0L).symbol("BTCUSDT").direction(direction)
            .entryPrice(BigDecimal.valueOf(entry))
            .stopLossPrice(BigDecimal.valueOf(entry * 0.99))
            .takeProfitPrice(BigDecimal.valueOf(entry * 1.02))
            .positionSize(BigDecimal.valueOf(size))
            .status("CLOSED")
            .outcome(Map.of("exit_price", exit, "realized_pnl", pnl, "outcome", pnl > 0 ? "TP" : "SL"))
            .openedAt(Instant.now().minusSeconds(3600))
            .closedAt(Instant.now())
            .build();
    }

    @Test
    void metrics_zeroTrades_returnsZeros() {
        TradeLogRepository repo = mock(TradeLogRepository.class);
        when(repo.findByUserIdOrderByCreatedAtDesc(0L)).thenReturn(List.of());

        PaperMetricsService svc = new PaperMetricsService(repo, 500);
        PaperMetricsService.Metrics m = svc.computeRolling(28);

        assertThat(m.tradeCount()).isEqualTo(0);
        assertThat(m.winRate()).isNull();
        assertThat(m.sharpe()).isNull();
        assertThat(m.maxDrawdownPct()).isNull();
    }

    @Test
    void metrics_computesWinRateAndPnl() {
        TradeLogRepository repo = mock(TradeLogRepository.class);
        when(repo.findByUserIdOrderByCreatedAtDesc(0L)).thenReturn(List.of(
            closed("t1", "LONG", 100, 102, 1.0),  // +2 win
            closed("t2", "LONG", 100, 99,  1.0),  // -1 loss
            closed("t3", "LONG", 100, 101.5, 1.0) // +1.5 win
        ));

        PaperMetricsService svc = new PaperMetricsService(repo, 500);
        PaperMetricsService.Metrics m = svc.computeRolling(28);

        assertThat(m.tradeCount()).isEqualTo(3);
        assertThat(m.winRate()).isEqualTo(2.0 / 3.0);
        assertThat(m.totalPnl()).isEqualTo(2.5);
    }

    @Test
    void gateStatus_reflectsCriteriaFromSpec() {
        TradeLogRepository repo = mock(TradeLogRepository.class);
        when(repo.findByUserIdOrderByCreatedAtDesc(0L)).thenReturn(List.of());

        PaperMetricsService svc = new PaperMetricsService(repo, 500);
        PaperMetricsService.Gate g = svc.gateStatus(svc.computeRolling(28));

        // Zero trades: all criteria fail.
        assertThat(g.windowPass()).isFalse();
        assertThat(g.drawdownPass()).isFalse();
        assertThat(g.tradeCountPass()).isFalse();
        assertThat(g.allPass()).isFalse();
    }
    @Test
    void firstLossUsesOpeningCapitalAndClosureOrder() {
        Instant now = Instant.parse("2026-06-01T00:00:00Z");
        TradeLog prior = closed("prior", "LONG", 100, 200, 1);
        prior.setOpenedAt(now.minusSeconds(40 * 86400));
        prior.setClosedAt(now.minusSeconds(35 * 86400));
        TradeLog loss = closed("loss", "LONG", 100, 40, 1);
        loss.setClosedAt(now.minusSeconds(3 * 86400));
        TradeLog win = closed("win", "LONG", 100, 130, 1);
        win.setClosedAt(now.minusSeconds(2 * 86400));
        TradeLogRepository repo = mock(TradeLogRepository.class);
        when(repo.findByUserIdOrderByCreatedAtDesc(0L)).thenReturn(List.of(win, loss, prior));
        var metrics = new PaperMetricsService(repo, 500).computeRolling(28, now);
        assertThat(metrics.maxDrawdownPct()).isEqualTo(0.10);
        assertThat(metrics.observedDays()).isEqualTo(28);
        assertThat(metrics.totalPnl()).isEqualTo(-30);
        assertThat(metrics.sharpe()).isCloseTo(-1.381183, org.assertj.core.data.Offset.offset(0.001));
    }

    @Test
    void missingRealizedPnlIsReported() {
        var trade = closed("old", "SHORT", 10, 9, 1);
        trade.setOutcome(Map.of("outcome", "TP"));
        var repo = mock(TradeLogRepository.class);
        when(repo.findByUserIdOrderByCreatedAtDesc(0L)).thenReturn(List.of(trade));
        var metrics = new PaperMetricsService(repo, 500).computeRolling(28);
        assertThat(metrics.missingPnlCount()).isOne();
        assertThat(metrics.tradeCount()).isZero();
        assertThat(metrics.maxDrawdownPct()).isNull();
    }

    @Test
    void rejectsUnboundedWindow() {
        var service = new PaperMetricsService(mock(TradeLogRepository.class), 500);
        for (int days : List.of(0, -1, 366)) {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.computeRolling(days))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
        }
    }
}
