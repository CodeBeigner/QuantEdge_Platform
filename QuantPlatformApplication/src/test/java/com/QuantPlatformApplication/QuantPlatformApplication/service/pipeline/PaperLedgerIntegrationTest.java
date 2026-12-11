package com.QuantPlatformApplication.QuantPlatformApplication.service.pipeline;

import com.QuantPlatformApplication.QuantPlatformApplication.engine.model.Action;
import com.QuantPlatformApplication.QuantPlatformApplication.engine.model.RiskParameters;
import com.QuantPlatformApplication.QuantPlatformApplication.engine.model.TradeSignal;
import com.QuantPlatformApplication.QuantPlatformApplication.repository.TradeLogRepository;
import com.QuantPlatformApplication.QuantPlatformApplication.service.ExecutionModeRouter;
import com.QuantPlatformApplication.QuantPlatformApplication.service.paper.PaperTradePersister;
import com.QuantPlatformApplication.QuantPlatformApplication.service.risk.TradeRiskEngine;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Transactional
class PaperLedgerIntegrationTest {
    @Autowired TradeRiskEngine risk;
    @Autowired ExecutionModeRouter router;
    @Autowired TradeLogRepository ledger;
    @Autowired PaperTradePersister persister;

    @Test
    void fractionalFillAndExitReachTheNextRiskEvaluation() {
        var signal = TradeSignal.builder().symbol("TEST_PERP").action(Action.BUY)
            .entryPrice(50000).stopLossPrice(49500).takeProfitPrice(51000)
            .strategyName("LifecycleFixture").confidence(.8).build();
        var limits = RiskParameters.builder().build();
        var check = risk.evaluate(signal.toTradeRequest(), 500, 500, 0, 0, Set.of(), limits);
        assertThat(check.isApproved()).isTrue();
        router.route(signal, check, "AUTONOMOUS");
        var trade = ledger.findByUserIdAndSymbolAndStatus(0L, "TEST_PERP", "OPEN").get(0);
        assertThat(trade.getPositionSize()).isEqualByComparingTo("0.01");
        var day = LocalDate.now(ZoneOffset.UTC);
        var state = AccountStateTracker.restore(ledger.findByUserIdOrderByCreatedAtDesc(0L), 500, 500, day);
        assertThat(state.getCurrentExposure()).isEqualTo(500);
        assertThat(risk.evaluate(signal.toTradeRequest(), state.getCurrentBalance(), state.getPeakEquity(),
            state.getCurrentExposure(), state.getDailyRealizedLoss(), state.getOpenPositionSymbols(), limits).isApproved()).isFalse();
        persister.markClosed(trade.getTradeId(), 49500, "SL", -5);
        var after = AccountStateTracker.restore(ledger.findByUserIdOrderByCreatedAtDesc(0L), 500, 500, day);
        assertThat(after.getCurrentBalance()).isEqualTo(495);
        assertThat(after.getDailyRealizedLoss()).isEqualTo(5);
        assertThat(after.getOpenPositionSymbols()).isEmpty();
    }
}
