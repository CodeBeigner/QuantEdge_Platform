import type { TradeLog } from '@/types';

export function confidencePercent(log: TradeLog): number | null {
  if (log.confidence == null || !Number.isFinite(log.confidence)) return null;
  return log.confidence >= 0 && log.confidence <= 1 ? log.confidence * 100 : log.confidence;
}

export function plannedRiskReward(log: TradeLog): string {
  const netTarget = log.explanation?.planned_r;
  if (typeof netTarget === 'number' && Number.isFinite(netTarget)) return '1:' + netTarget.toFixed(1);
  if (!log.entryPrice || !log.stopLossPrice || !log.takeProfitPrice) return '—';
  const risk = Math.abs(log.entryPrice - log.stopLossPrice);
  const reward = Math.abs(log.takeProfitPrice - log.entryPrice);
  return risk > 0 ? '1:' + (reward / risk).toFixed(1) : '—';
}
