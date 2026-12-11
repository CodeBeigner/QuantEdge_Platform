package com.QuantPlatformApplication.QuantPlatformApplication.model.dto;

import lombok.Data;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;

@Data
public class RiskConfigRequest {
    @DecimalMin("0.0001") @DecimalMax("1") @Digits(integer = 1, fraction = 4)
    private BigDecimal riskPerTradePct;
    @DecimalMin("0.01") @Digits(integer = 4, fraction = 2)
    private BigDecimal maxEffectiveLeverage;
    @DecimalMin("0.0001") @DecimalMax("1") @Digits(integer = 1, fraction = 4)
    private BigDecimal dailyLossHaltPct;
    @DecimalMin("0.0001") @DecimalMax("1") @Digits(integer = 1, fraction = 4)
    private BigDecimal maxDrawdownPct;
    @Min(1)
    private Integer maxConcurrentPositions;
    @DecimalMin("0.0001") @DecimalMax("1") @Digits(integer = 1, fraction = 4)
    private BigDecimal maxStopDistancePct;
    @DecimalMin("0.01") @Digits(integer = 2, fraction = 2)
    private BigDecimal minRiskRewardRatio;
    @DecimalMin("0.0001") @DecimalMax("1") @Digits(integer = 1, fraction = 4)
    private BigDecimal feeImpactThreshold;
    @Pattern(regexp = "AUTONOMOUS|HUMAN_IN_LOOP")
    private String executionMode;
}
