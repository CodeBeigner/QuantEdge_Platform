export interface PaperMetrics {
  tradeCount: number;
  winRate: number | null;
  sharpe: number | null;
  maxDrawdownPct: number | null;
  totalPnl: number;
  winningTrades: number;
  windowDays: number;
  observedDays: number;
  missingPnlCount: number;
}

export interface PaperGate {
  sharpePass: boolean;
  drawdownPass: boolean;
  winRatePass: boolean;
  tradeCountPass: boolean;
  windowPass: boolean;
  allPass: boolean;
}

export interface PaperMetricsResponse {
  metrics: PaperMetrics;
  gate: PaperGate;
  criteria: Record<string, string>;
}

export interface PaperTrade {
  id: number;
  tradeId: string;
  symbol: string;
  direction: 'LONG' | 'SHORT';
  strategyName: string;
  entryPrice: number;
  stopLossPrice: number;
  takeProfitPrice: number;
  positionSize: number;
  effectiveLeverage: number;
  confidence: number | null;
  explanation: Record<string, unknown>;
  outcome: Record<string, unknown> | null;
  status: 'OPEN' | 'CLOSED';
  openedAt: string;
  closedAt: string | null;
}

export interface QuoteSessionStatus {
  enabled: boolean;
  armed: boolean;
  openPosition: boolean;
  feed: string;
  message: string;
  received: number;
  rejected: number;
  evaluated: number;
  fills: number;
  arrivalLagMs: number | null;
  ageMs: number | null;
  bid: number | null;
  ask: number | null;
  imbalance: number | null;
  p50Us: number | null;
  p99Us: number | null;
  lastCommitUs: number | null;
  risingTrend: boolean;
  stale: number;
  invalid: number;
  outOfOrder: number;
  future: number;
  evidence: { closed: number; wins: number; netPnl: number; sumR: number; nextTargetR: number; winLower95: number | null } | null;
  plannedRisk: number | null;
  plannedR: number | null;
}
