package com.QuantPlatformApplication.QuantPlatformApplication.engine;

import com.QuantPlatformApplication.QuantPlatformApplication.engine.model.*;
import com.QuantPlatformApplication.QuantPlatformApplication.engine.strategy.MultiTimeFrameStrategy;
import com.QuantPlatformApplication.QuantPlatformApplication.engine.trading.FeeModel;
import com.QuantPlatformApplication.QuantPlatformApplication.engine.trading.SlippageModel;
import com.QuantPlatformApplication.QuantPlatformApplication.service.pipeline.CandleAggregator;
import com.QuantPlatformApplication.QuantPlatformApplication.service.pipeline.IndicatorCalculator;
import com.QuantPlatformApplication.QuantPlatformApplication.service.risk.TradeRiskEngine;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Realistic multi-timeframe backtesting engine.
 *
 * Steps through 15m candles, builds multi-timeframe data (1h, 4h),
 * runs strategies through the risk engine, and tracks P&L with
 * fees, slippage, and funding costs.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MultiTimeFrameBacktestEngine {

    private final CandleAggregator candleAggregator;
    private final IndicatorCalculator indicatorCalculator;
    private final TradeRiskEngine tradeRiskEngine;

    // Warm up all three indicator timeframes before evaluating the first signal.
    private static final int MIN_CANDLES_BEFORE_EVAL = 960;
    private static final int MAX_WINDOW_SIZE = 960;
    private static final int EVAL_INTERVAL = 4; // evaluate every 4th candle (1 hour equivalent)
    private static final long FUNDING_INTERVAL_SECONDS = 8 * 3600L;

    /**
     * Run backtest simulation.
     */
    public MultiTimeFrameBacktestResult run(List<MultiTimeFrameStrategy> strategies,
                                             List<Candle> candles15m,
                                             BacktestConfig config) {
        if (config.isUseMetaFilter() || config.getRiskParameters().isUseMetaFilter()) {
            throw new IllegalArgumentException("Historical ML scoring requires an as-of model and feature snapshot");
        }
        // Initialize state
        double balance = config.getInitialCapital();
        double peakEquity = balance;
        double totalFees = 0;
        double totalSlippage = 0;
        double totalFundingPaid = 0;
        double grossProfit = 0;
        double grossLoss = 0;
        double dailyRealizedLoss = 0;
        long tradingDay = Long.MIN_VALUE;

        List<Double> equityCurve = new ArrayList<>();
        List<Map<String, Object>> tradeLog = new ArrayList<>();
        Map<String, OpenPosition> openPositions = new HashMap<>(); // key: strategyName + "|" + symbol
        Map<String, int[]> strategyStats = new HashMap<>(); // strategyName -> [wins, total]

        // Initialize strategy stats
        for (MultiTimeFrameStrategy s : strategies) {
            strategyStats.put(s.getName(), new int[]{0, 0});
        }

        // Track exposure for risk engine
        Set<String> openPositionSymbols = new HashSet<>();
        double currentExposure = 0;

        equityCurve.add(balance);

        // Step through candles
        for (int i = 0; i < candles15m.size(); i++) {
            Candle currentCandle = candles15m.get(i);

            long epoch = currentCandle.timestamp().getEpochSecond();
            long day = Math.floorDiv(epoch, 86400L);
            if (day != tradingDay) {
                dailyRealizedLoss = 0;
                tradingDay = day;
            }
            boolean finalBar = i == candles15m.size() - 1;
            // Funding settles at the bar open on positions carried across the boundary.
            if (epoch % FUNDING_INTERVAL_SECONDS == 0) {
                for (OpenPosition pos : openPositions.values()) {
                    double payment = currentCandle.open() * pos.positionSize * config.getFundingRatePer8h()
                        * (pos.isLong ? 1 : -1);
                    pos.fundingPaid += payment;
                    totalFundingPaid += payment;
                    balance -= payment;
                }
            }

            // Check open positions for stop/TP hits on every candle
            List<String> positionsToClose = new ArrayList<>();
            for (Map.Entry<String, OpenPosition> entry : openPositions.entrySet()) {
                OpenPosition pos = entry.getValue();
                Double exitPrice = checkPositionExit(pos, currentCandle);
                if (exitPrice == null && finalBar) exitPrice = currentCandle.close();
                if (exitPrice != null) {
                    // Apply slippage on exit
                    double slippedExit = pos.isLong
                        ? SlippageModel.applyToSell(exitPrice, config.getSlippageBps())
                        : SlippageModel.applyToBuy(exitPrice, config.getSlippageBps());
                    double slippageAmount = Math.abs(slippedExit - exitPrice);
                    totalSlippage += slippageAmount * pos.positionSize;

                    // Calculate P&L
                    double directionMultiplier = pos.isLong ? 1.0 : -1.0;
                    double rawPnl = (slippedExit - pos.entryPrice) * pos.positionSize * directionMultiplier;

                    // Apply exit fee
                    double exitNotional = slippedExit * pos.positionSize;
                    double exitFee = FeeModel.exitFee(exitNotional, config.getMakerFeePct(),
                            config.getTakerFeePct(), config.isUseMakerOrders());
                    totalFees += exitFee;

                    balance += rawPnl - exitFee;
                    double netPnl = rawPnl - exitFee - pos.entryFee - pos.fundingPaid;

                    if (netPnl > 0) {
                        grossProfit += netPnl;
                        strategyStats.get(pos.strategyName)[0]++; // win
                    } else {
                        grossLoss += Math.abs(netPnl);
                        if (netPnl < 0) {
                            dailyRealizedLoss += Math.abs(netPnl);
                        }
                    }
                    strategyStats.get(pos.strategyName)[1]++; // total

                    // Log trade
                    Map<String, Object> trade = new LinkedHashMap<>();
                    trade.put("strategy", pos.strategyName);
                    trade.put("symbol", pos.symbol);
                    trade.put("direction", pos.isLong ? "LONG" : "SHORT");
                    trade.put("entryPrice", pos.entryPrice);
                    trade.put("exitPrice", slippedExit);
                    trade.put("positionSize", pos.positionSize);
                    trade.put("pnl", netPnl);
                    trade.put("fundingPaid", pos.fundingPaid);
                    trade.put("fees", pos.entryFee + exitFee);
                    tradeLog.add(trade);

                    // Track exposure removal
                    currentExposure -= pos.entryPrice * pos.positionSize;
                    currentExposure = Math.max(0, currentExposure);
                    positionsToClose.add(entry.getKey());
                }
            }

            // Remove closed positions
            for (String key : positionsToClose) {
                OpenPosition closed = openPositions.remove(key);
                if (closed != null) {
                    // Rebuild open position symbols from remaining positions
                    openPositionSymbols.clear();
                    for (OpenPosition p : openPositions.values()) {
                        openPositionSymbols.add(p.symbol);
                    }
                }
            }

            // Update peak equity
            if (balance > peakEquity) {
                peakEquity = balance;
            }

            // Stop if bankrupt
            if (balance <= 0) {
                log.warn("Backtest stopped: balance hit zero at candle {}", i);
                balance = 0;
                equityCurve.add(balance);
                break;
            }

            if (finalBar) {
                equityCurve.add(balance);
                break;
            }

            // Only evaluate strategies every EVAL_INTERVAL candles and after minimum warmup
            if (i < MIN_CANDLES_BEFORE_EVAL || i % EVAL_INTERVAL != 0) {
                // Still record equity periodically (every eval interval)
                if (i % EVAL_INTERVAL == 0) {
                    equityCurve.add(balance);
                }
                continue;
            }

            // Build window of last MAX_WINDOW_SIZE 15m candles (NO look-ahead)
            int windowStart = Math.max(0, i + 1 - MAX_WINDOW_SIZE);
            List<Candle> window15m = candles15m.subList(windowStart, i + 1);

            // Aggregate to higher timeframes
            List<Candle> candles1h = candleAggregator.aggregate(window15m, TimeFrame.M15, TimeFrame.H1);
            List<Candle> candles4h = candleAggregator.aggregate(window15m, TimeFrame.M15, TimeFrame.H4);

            // Calculate indicators for each timeframe
            IndicatorSnapshot ind15m = indicatorCalculator.calculate(new ArrayList<>(window15m), TimeFrame.M15);
            IndicatorSnapshot ind1h = indicatorCalculator.calculate(candles1h, TimeFrame.H1);
            IndicatorSnapshot ind4h = indicatorCalculator.calculate(candles4h, TimeFrame.H4);

            // Skip if we don't have enough data for indicators
            if (ind15m == null) {
                equityCurve.add(balance);
                continue;
            }

            // Build MultiTimeFrameData
            MultiTimeFrameData data = MultiTimeFrameData.builder()
                .symbol(config.getSymbol())
                .currentPrice(currentCandle.close())
                .currentVolume(currentCandle.volume())
                .candles15m(new ArrayList<>(window15m))
                .candles1h(candles1h)
                .candles4h(candles4h)
                .indicators15m(ind15m)
                .indicators1h(ind1h)
                .indicators4h(ind4h)
                .fundingRate(config.getFundingRatePer8h())
                .fundingRateHistory(List.of())
                .build();

            // Run each strategy
            for (MultiTimeFrameStrategy strategy : strategies) {
                String posKey = strategy.getName() + "|" + config.getSymbol();

                // Skip if already have position for this strategy+symbol
                if (openPositions.containsKey(posKey)) {
                    continue;
                }

                try {
                    Optional<TradeSignal> signalOpt = strategy.analyze(data);
                    if (signalOpt.isEmpty()) {
                        continue;
                    }

                    TradeSignal signal = signalOpt.get();
                    if (signal.getAction() == Action.HOLD) {
                        continue;
                    }

                    // Convert to TradeRequest
                    TradeRequest request = signal.toTradeRequest();

                    // Run through risk engine
                    RiskCheckResult riskResult = tradeRiskEngine.evaluate(
                        request, balance, peakEquity, currentExposure,
                        dailyRealizedLoss, openPositionSymbols, config.getRiskParameters()
                    );

                    if (!riskResult.isApproved()) {
                        log.debug("Trade rejected for {}: {}", signal.getSymbol(), riskResult.getRejectionReasons());
                        continue;
                    }

                    // Open position with slippage on entry
                    double entryPrice = signal.getEntryPrice();
                    boolean isLong = signal.getAction() == Action.BUY;
                    double slippedEntry = isLong
                        ? SlippageModel.applyToBuy(entryPrice, config.getSlippageBps())
                        : SlippageModel.applyToSell(entryPrice, config.getSlippageBps());
                    double slippageAmount = Math.abs(slippedEntry - entryPrice);
                    totalSlippage += slippageAmount * riskResult.getPositionSize();

                    // Apply entry fee
                    double entryNotional = slippedEntry * riskResult.getPositionSize();
                    double entryFee = FeeModel.entryFee(entryNotional, config.getMakerFeePct(),
                            config.getTakerFeePct(), config.isUseMakerOrders());
                    totalFees += entryFee;
                    balance -= entryFee;

                    // Track position
                    OpenPosition pos = new OpenPosition(
                        signal.getSymbol(), strategy.getName(), slippedEntry,
                        signal.getStopLossPrice(), signal.getTakeProfitPrice(),
                        riskResult.getPositionSize(), isLong, entryFee
                    );
                    openPositions.put(posKey, pos);
                    openPositionSymbols.add(signal.getSymbol());
                    currentExposure += entryNotional;

                    log.debug("Opened {} position for {} via {}: entry={}, size={}, stop={}, tp={}",
                        isLong ? "LONG" : "SHORT", signal.getSymbol(), strategy.getName(),
                        slippedEntry, riskResult.getPositionSize(),
                        signal.getStopLossPrice(), signal.getTakeProfitPrice());

                } catch (Exception e) {
                    log.error("Strategy {} threw exception: {}", strategy.getName(), e.getMessage());
                }
            }

            equityCurve.add(balance);
        }

        // Count trades
        int totalTrades = tradeLog.size();
        int winningTrades = 0;
        int losingTrades = 0;
        for (Map<String, Object> trade : tradeLog) {
            double pnl = (double) trade.get("pnl");
            if (pnl > 0) winningTrades++;
            else losingTrades++;
        }

        // Calculate metrics
        double totalReturnPct = (balance - config.getInitialCapital()) / config.getInitialCapital() * 100;
        double winRate = totalTrades > 0 ? (double) winningTrades / totalTrades * 100 : 0;
        double profitFactor = grossLoss > 0 ? grossProfit / grossLoss : 0;
        double maxDrawdownPct = calculateMaxDrawdown(equityCurve);
        double sharpeRatio = calculateSharpe(equityCurve);

        // Per-strategy win rate
        Map<String, Double> perStrategyWinRate = new HashMap<>();
        for (Map.Entry<String, int[]> entry : strategyStats.entrySet()) {
            int[] stats = entry.getValue();
            perStrategyWinRate.put(entry.getKey(), stats[1] > 0 ? (double) stats[0] / stats[1] * 100 : 0.0);
        }

        return MultiTimeFrameBacktestResult.builder()
            .initialCapital(config.getInitialCapital())
            .finalCapital(balance)
            .totalReturnPct(totalReturnPct)
            .sharpeRatio(sharpeRatio)
            .maxDrawdownPct(maxDrawdownPct)
            .winRate(winRate)
            .totalTrades(totalTrades)
            .winningTrades(winningTrades)
            .losingTrades(losingTrades)
            .profitFactor(profitFactor)
            .totalFees(totalFees)
            .totalSlippage(totalSlippage)
            .totalFundingPaid(totalFundingPaid)
            .equityCurve(equityCurve)
            .tradeLog(tradeLog)
            .perStrategyWinRate(perStrategyWinRate)
            .build();
    }

    /**
     * Check if the current candle triggers a stop-loss or take-profit exit.
     * Returns the exit price, or null if no exit.
     */
    private Double checkPositionExit(OpenPosition pos, Candle candle) {
        if (pos.isLong) {
            // For longs: check if low hit stop, high hit TP
            if (candle.low() <= pos.stopLoss) {
                return pos.stopLoss; // stopped out
            }
            if (candle.high() >= pos.takeProfit) {
                return pos.takeProfit; // TP hit
            }
        } else {
            // For shorts: check if high hit stop, low hit TP
            if (candle.high() >= pos.stopLoss) {
                return pos.stopLoss; // stopped out
            }
            if (candle.low() <= pos.takeProfit) {
                return pos.takeProfit; // TP hit
            }
        }
        return null;
    }

    /**
     * Calculate max drawdown from equity curve as a percentage.
     */
    private double calculateMaxDrawdown(List<Double> equityCurve) {
        if (equityCurve.size() < 2) return 0;
        double peak = equityCurve.get(0);
        double maxDrawdown = 0;
        for (double equity : equityCurve) {
            if (equity > peak) {
                peak = equity;
            }
            double drawdown = (peak - equity) / peak;
            maxDrawdown = Math.max(maxDrawdown, drawdown);
        }
        return maxDrawdown * 100; // as percentage
    }

    /**
     * Calculate annualized Sharpe ratio from equity curve.
     * Uses step returns (each equity point is ~1 hour apart).
     */
    private double calculateSharpe(List<Double> equityCurve) {
        if (equityCurve.size() < 3) return 0;

        // Calculate returns between equity curve points
        List<Double> returns = new ArrayList<>();
        for (int i = 1; i < equityCurve.size(); i++) {
            if (equityCurve.get(i - 1) > 0) {
                returns.add((equityCurve.get(i) - equityCurve.get(i - 1)) / equityCurve.get(i - 1));
            }
        }

        if (returns.isEmpty()) return 0;

        // Mean return
        double meanReturn = returns.stream().mapToDouble(Double::doubleValue).average().orElse(0);

        // Standard deviation
        double variance = returns.stream()
            .mapToDouble(r -> (r - meanReturn) * (r - meanReturn))
            .average().orElse(0);
        double stdDev = Math.sqrt(variance);

        if (stdDev == 0) return 0;

        // Equity is sampled hourly in a continuously traded market.
        double annualizationFactor = Math.sqrt(365 * 24);
        return (meanReturn / stdDev) * annualizationFactor;
    }

    /**
     * Internal class to track an open position.
     */
    private static class OpenPosition {
        final String symbol;
        final String strategyName;
        final double entryPrice;
        final double stopLoss;
        final double takeProfit;
        final double positionSize;
        final boolean isLong;
        final double entryFee;
        double fundingPaid;

        OpenPosition(String symbol, String strategyName, double entryPrice,
                     double stopLoss, double takeProfit, double positionSize,
                     boolean isLong, double entryFee) {
            this.symbol = symbol;
            this.strategyName = strategyName;
            this.entryPrice = entryPrice;
            this.stopLoss = stopLoss;
            this.takeProfit = takeProfit;
            this.positionSize = positionSize;
            this.isLong = isLong;
            this.entryFee = entryFee;
        }
    }
}
