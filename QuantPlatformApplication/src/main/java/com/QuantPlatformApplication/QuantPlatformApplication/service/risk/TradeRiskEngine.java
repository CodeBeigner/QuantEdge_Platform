package com.QuantPlatformApplication.QuantPlatformApplication.service.risk;

import com.QuantPlatformApplication.QuantPlatformApplication.engine.model.*;
import com.QuantPlatformApplication.QuantPlatformApplication.service.ml.MetaFilterGate;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Slf4j
@Component
@lombok.RequiredArgsConstructor
public class TradeRiskEngine {

    private final MetaFilterGate metaFilterGate;

    public RiskCheckResult evaluate(TradeRequest request, double currentBalance, double peakEquity,
                                    double currentExposure, double dailyRealizedLoss,
                                    Set<String> openPositionSymbols, RiskParameters params) {

        return evaluate(request, currentBalance, peakEquity, currentExposure, dailyRealizedLoss, openPositionSymbols, params, Double.POSITIVE_INFINITY);
    }

    public RiskCheckResult evaluate(TradeRequest request, double currentBalance, double peakEquity,
                                    double currentExposure, double dailyRealizedLoss,
                                    Set<String> openPositionSymbols, RiskParameters params, double sizeLimit) {
        // Early guards: non-tradeable action, invalid balance/equity, invalid prices
        if (!Double.isFinite(currentBalance) || !Double.isFinite(peakEquity)
                || !Double.isFinite(currentExposure) || currentExposure < 0
                || !Double.isFinite(dailyRealizedLoss) || dailyRealizedLoss < 0
                || !Double.isFinite(request.getEntryPrice()) || !Double.isFinite(request.getTakeProfitPrice())
                || !Double.isFinite(request.getStopLossPrice()) || request.getAction() == null) {
            return RiskCheckResult.reject(List.of("Invalid price, action or account state"));
        }
        if (request.getAction() == Action.HOLD) {
            return RiskCheckResult.reject(List.of("HOLD action is not a tradeable request"));
        }
        if (currentBalance <= 0) {
            return RiskCheckResult.reject(List.of("Cannot trade with zero or negative balance"));
        }
        if (peakEquity <= 0) {
            return RiskCheckResult.reject(List.of("Cannot trade with zero or negative peak equity"));
        }
        if (request.getEntryPrice() <= 0) {
            return RiskCheckResult.reject(List.of("Entry price must be positive"));
        }
        if (request.getTakeProfitPrice() <= 0) {
            return RiskCheckResult.reject(List.of("Take-profit price must be positive"));
        }

        List<String> rejections = new ArrayList<>();

        // CHECK 6: Stop-loss validation (run first — other checks depend on stop distance)
        double stopDistance = validateStopLoss(request, params, rejections);
        if (stopDistance <= 0 && !rejections.isEmpty()) {
            return RiskCheckResult.reject(rejections);
        }

        // CHECK 1: Position sizing
        double positionSize = Math.min(sizeLimit, currentBalance * params.getRiskPerTradePct() / stopDistance);
        double riskAmount = positionSize * stopDistance;
        double notionalValue = positionSize * request.getEntryPrice();

        if (!Double.isFinite(notionalValue) || notionalValue <= 0 || !Double.isFinite(riskAmount)) {
            return RiskCheckResult.reject(List.of("Invalid position size"));
        }

        // CHECK: Risk-reward ratio (validate TP direction)
        boolean isLong = request.getAction() == Action.BUY;
        double rewardDistance;
        if (isLong) {
            if (request.getTakeProfitPrice() <= request.getEntryPrice()) {
                rejections.add("Take-profit must be above entry for BUY orders");
                rewardDistance = 0;
            } else {
                rewardDistance = request.getTakeProfitPrice() - request.getEntryPrice();
            }
        } else {
            if (request.getTakeProfitPrice() >= request.getEntryPrice()) {
                rejections.add("Take-profit must be below entry for SELL orders");
                rewardDistance = 0;
            } else {
                rewardDistance = request.getEntryPrice() - request.getTakeProfitPrice();
            }
        }
        double rrRatio = stopDistance > 0 ? rewardDistance / stopDistance : 0;
        if (rrRatio < params.getMinRiskRewardRatio()) {
            rejections.add(String.format("Risk:reward ratio %.2f below minimum %.1f",
                    rrRatio, params.getMinRiskRewardRatio()));
        }

        // CHECK 2: Effective leverage
        double newTotalExposure = currentExposure + notionalValue;
        double effectiveLeverage = newTotalExposure / currentBalance;
        if (effectiveLeverage > params.getMaxEffectiveLeverage()) {
            rejections.add(String.format("Effective leverage %.1fx exceeds max %.1fx",
                    effectiveLeverage, params.getMaxEffectiveLeverage()));
        }

        // CHECK 3: Daily loss limit
        double dailyLossLimit = peakEquity * params.getDailyLossHaltPct();
        if (dailyRealizedLoss >= dailyLossLimit) {
            rejections.add(String.format("Daily loss $%.2f hit daily loss limit $%.2f (%.0f%% of starting balance)",
                    dailyRealizedLoss, dailyLossLimit, params.getDailyLossHaltPct() * 100));
        }

        // CHECK 4: Max drawdown
        double drawdownPct = (peakEquity - currentBalance) / peakEquity;
        if (drawdownPct >= params.getMaxDrawdownPct()) {
            rejections.add(String.format("Drawdown %.1f%% exceeds max %.0f%%",
                    drawdownPct * 100, params.getMaxDrawdownPct() * 100));
        }

        // CHECK 5: Concurrent positions
        if (openPositionSymbols.size() >= params.getMaxConcurrentPositions()) {
            rejections.add(String.format("Already %d concurrent positions (max %d)",
                    openPositionSymbols.size(), params.getMaxConcurrentPositions()));
        }
        if (openPositionSymbols.contains(request.getSymbol())) {
            rejections.add(String.format("Already have open position in %s", request.getSymbol()));
        }

        // CHECK 7: Fee impact
        double estimatedFees = notionalValue * params.getEstimatedRoundTripFeePct();
        double feeImpact = riskAmount > 0 ? estimatedFees / riskAmount : Double.MAX_VALUE;
        if (feeImpact > params.getFeeImpactThreshold()) {
            rejections.add(String.format("Fees $%.2f are %.0f%% of risk $%.2f (max %.0f%%)",
                    estimatedFees, feeImpact * 100, riskAmount, params.getFeeImpactThreshold() * 100));
        }

        // CHECK 8: Meta-labeler filter (Plan 4)
        // Skipped when rejections already exist — no point scoring a doomed signal.
        // Fail-open policy inside MetaFilterGate: ml-service down => allow + Telegram alert.
        if (rejections.isEmpty() && params.isUseMetaFilter()) {
            String metaSymbol = params.getMetaSymbol() != null && !params.getMetaSymbol().isEmpty()
                ? params.getMetaSymbol() : request.getSymbol();
            MetaFilterGate.Decision metaDecision = metaFilterGate.checkWithThreshold(
                metaSymbol,
                request.getAction() == Action.BUY ? "LONG" : "SHORT",
                request.getEntryPrice(),
                0.02, // tp_pct matching meta training default
                0.01, // sl_pct matching meta training default
                params.getMetaThreshold()
            );
            if (!metaDecision.allow()) {
                rejections.add("Meta-filter: " + metaDecision.reason());
            }
        }

        if (!rejections.isEmpty()) {
            log.warn("Trade REJECTED for {}: {}", request.getSymbol(), rejections);
            return RiskCheckResult.reject(rejections);
        }

        int nominalLeverage = calculateNominalLeverage(notionalValue, currentBalance);

        log.info("Trade APPROVED for {}: size={}, risk=${}, effLev={}x, nomLev={}x",
                request.getSymbol(), positionSize, riskAmount, effectiveLeverage, nominalLeverage);

        return RiskCheckResult.approve(positionSize, riskAmount, effectiveLeverage, nominalLeverage);
    }

    private double validateStopLoss(TradeRequest request, RiskParameters params,
                                     List<String> rejections) {
        if (request.getStopLossPrice() <= 0) {
            rejections.add("Stop-loss is mandatory — no trade without a stop");
            return 0;
        }

        boolean isLong = request.getAction() == Action.BUY;
        double stopDistance;

        if (isLong) {
            if (request.getStopLossPrice() >= request.getEntryPrice()) {
                rejections.add("Stop-loss must be below entry for BUY orders");
                return 0;
            }
            stopDistance = request.getEntryPrice() - request.getStopLossPrice();
        } else {
            if (request.getStopLossPrice() <= request.getEntryPrice()) {
                rejections.add("Stop-loss must be above entry for SELL orders");
                return 0;
            }
            stopDistance = request.getStopLossPrice() - request.getEntryPrice();
        }

        double stopPct = stopDistance / request.getEntryPrice();
        if (stopPct > params.getMaxStopDistancePct()) {
            rejections.add(String.format("Stop distance %.2f%% exceeds max %.0f%%",
                    stopPct * 100, params.getMaxStopDistancePct() * 100));
            return 0;
        }

        return stopDistance;
    }

    private int calculateNominalLeverage(double notionalValue, double balance) {
        double rawLeverage = notionalValue / balance;
        if (rawLeverage <= 3) return 10;
        if (rawLeverage <= 5) return 10;
        if (rawLeverage <= 10) return 15;
        if (rawLeverage <= 15) return 20;
        return 25;
    }
}
