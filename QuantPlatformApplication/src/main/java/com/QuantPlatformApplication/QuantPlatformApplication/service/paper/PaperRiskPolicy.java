package com.QuantPlatformApplication.QuantPlatformApplication.service.paper;

import com.QuantPlatformApplication.QuantPlatformApplication.engine.model.RiskParameters;
import com.QuantPlatformApplication.QuantPlatformApplication.model.dto.RiskConfigRequest;
import com.QuantPlatformApplication.QuantPlatformApplication.model.entity.RiskConfig;
import com.QuantPlatformApplication.QuantPlatformApplication.repository.RiskConfigRepository;
import com.QuantPlatformApplication.QuantPlatformApplication.repository.TradeLogRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PaperRiskPolicy {
    private final RiskConfigRepository configs;
    private final TradeLogRepository ledger;
    private final String defaultMode;

    public PaperRiskPolicy(RiskConfigRepository configs, TradeLogRepository ledger,
                           @Value("${quantedge.paper.mode:AUTONOMOUS}") String defaultMode) {
        this.configs = configs;
        this.ledger = ledger;
        this.defaultMode = defaultMode;
    }

    public RiskConfig current() {
        return configs.findByUserId(0L).orElseGet(() ->
            RiskConfig.builder().userId(0L).executionMode(defaultMode).build());
    }

    @Transactional
    public RiskConfig update(RiskConfigRequest request) {
        ledger.lockPaperEntryPermission();
        RiskConfig config = current();
        if (request.getRiskPerTradePct() != null) config.setRiskPerTradePct(request.getRiskPerTradePct());
        if (request.getMaxEffectiveLeverage() != null) config.setMaxEffectiveLeverage(request.getMaxEffectiveLeverage());
        if (request.getDailyLossHaltPct() != null) config.setDailyLossHaltPct(request.getDailyLossHaltPct());
        if (request.getMaxDrawdownPct() != null) config.setMaxDrawdownPct(request.getMaxDrawdownPct());
        if (request.getMaxConcurrentPositions() != null) config.setMaxConcurrentPositions(request.getMaxConcurrentPositions());
        if (request.getMaxStopDistancePct() != null) config.setMaxStopDistancePct(request.getMaxStopDistancePct());
        if (request.getMinRiskRewardRatio() != null) config.setMinRiskRewardRatio(request.getMinRiskRewardRatio());
        if (request.getFeeImpactThreshold() != null) config.setFeeImpactThreshold(request.getFeeImpactThreshold());
        if (request.getExecutionMode() != null) config.setExecutionMode(request.getExecutionMode());
        return configs.save(config);
    }

    public static RiskParameters parameters(RiskConfig config) {
        return RiskParameters.builder()
            .riskPerTradePct(config.getRiskPerTradePct().doubleValue())
            .maxEffectiveLeverage(config.getMaxEffectiveLeverage().doubleValue())
            .dailyLossHaltPct(config.getDailyLossHaltPct().doubleValue())
            .maxDrawdownPct(config.getMaxDrawdownPct().doubleValue())
            .maxConcurrentPositions(config.getMaxConcurrentPositions())
            .maxStopDistancePct(config.getMaxStopDistancePct().doubleValue())
            .minRiskRewardRatio("AUTONOMOUS".equals(config.getExecutionMode())
                ? Math.max(3, config.getMinRiskRewardRatio().doubleValue()) : config.getMinRiskRewardRatio().doubleValue())
            .feeImpactThreshold(config.getFeeImpactThreshold().doubleValue())
            .build();
    }
}
