import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import {
  Building2,
  ChevronLeft,
  ChevronRight,
  Loader2,
  Wallet,
  Shield,
  CheckCircle2,
} from 'lucide-react';
import { api } from '@/services/api';
import type { FirmProfile } from '@/types';

const FIRM_TYPES = [
  {
    value: 'QUANT_FUND' as const,
    label: 'Quantitative Hedge Fund',
    emoji: '📈',
  },
  {
    value: 'PROP_TRADING' as const,
    label: 'Proprietary Trading',
    emoji: '⚡',
  },
  {
    value: 'ASSET_MANAGEMENT' as const,
    label: 'Asset Management',
    emoji: '💼',
  },
  {
    value: 'RESEARCH_LAB' as const,
    label: 'Research Lab',
    emoji: '🔬',
  },
] as const;

const RISK_LEVELS = [
  { value: 'CONSERVATIVE' as const, label: 'Conservative', hint: 'Capital preservation' },
  { value: 'MODERATE' as const, label: 'Moderate', hint: 'Balanced approach' },
  { value: 'AGGRESSIVE' as const, label: 'Aggressive', hint: 'Higher risk / return' },
] as const;

type FirmType = (typeof FIRM_TYPES)[number]['value'];
type RiskAppetite = (typeof RISK_LEVELS)[number]['value'];

const STEPS = 3;

function StepDots({ step }: { step: number }) {
  return (
    <div className="mb-8 flex items-center gap-2" aria-hidden="true">
      {Array.from({ length: STEPS }, (_, i) => {
        const n = i + 1;
        const done = n < step;
        const active = n === step;
        return (
          <span
            key={n}
            className={`h-1 flex-1 rounded-full transition-all ${
              done
                ? 'bg-[var(--primary)]'
                : active
                  ? 'bg-[var(--primary)]'
                  : 'bg-[var(--outline)]/50'
            }`}
            title={`Step ${n}`}
          />
        );
      })}
    </div>
  );
}

export function FirmSetupPage() {
  const navigate = useNavigate();
  const [step, setStep] = useState(1);
  const [firmName, setFirmName] = useState('');
  const [firmType, setFirmType] = useState<FirmType | null>(null);
  const [initialCapital, setInitialCapital] = useState('');
  const [riskAppetite, setRiskAppetite] = useState<RiskAppetite | null>(null);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const capitalNum = Number.parseFloat(initialCapital.replace(/,/g, ''));
  const capitalValid = Number.isFinite(capitalNum) && capitalNum > 0;

  const canAdvance1 = firmName.trim().length > 0 && firmType !== null;
  const canAdvance2 = capitalValid && riskAppetite !== null;

  const goNext = () => {
    setError(null);
    if (step === 1 && canAdvance1) setStep(2);
    else if (step === 2 && canAdvance2) setStep(3);
  };

  const goBack = () => {
    setError(null);
    if (step > 1) setStep((s) => s - 1);
  };

  const handleSubmit = async () => {
    if (!firmType || !riskAppetite || !capitalValid) return;
    setIsSubmitting(true);
    setError(null);
    try {
      const firm: FirmProfile = await api.setupFirm(
        firmName.trim(),
        firmType,
        capitalNum,
        riskAppetite,
      );
      navigate('/dashboard', { replace: true, state: { firm } });
    } catch (err) {
      setError((err as Error).message);
    } finally {
      setIsSubmitting(false);
    }
  };

  const firmTypeLabel = FIRM_TYPES.find((f) => f.value === firmType)?.label ?? '—';
  const riskLabel = RISK_LEVELS.find((r) => r.value === riskAppetite)?.label ?? '—';

  return (
    <div className="firm-setup">
      <div className="mx-auto max-w-xl">
        <header className="page-header">
          <div><h1>Firm onboarding</h1><p className="subtitle">Step {step} of {STEPS} · {['Firm profile', 'Capital and risk', 'Review setup'][step - 1]}</p></div>
        </header>
        <div className="desk-panel p-5 sm:p-8">
          <StepDots step={step} />

          {error ? (
            <div
              role="alert"
              className="mb-6 rounded-xl border border-red-500/40 bg-red-950/60 px-4 py-3 text-sm text-red-200"
            >
              {error}
            </div>
          ) : null}

          {step === 1 ? (
            <div className="space-y-6 animate-in">
              <div>
                <label htmlFor="firm-name" className="mb-2 flex items-center gap-2 text-sm font-medium text-[var(--on-surface-variant)]">
                  <Building2 className="h-4 w-4 text-[var(--primary)]" aria-hidden />
                  Firm name
                </label>
                <input
                  type="text"
                  id="firm-name"
                  value={firmName}
                  onChange={(e) => setFirmName(e.target.value)}
                  placeholder="e.g. Apex Quant Partners"
                  className="w-full rounded-xl border border-[var(--outline-variant)] bg-[var(--surface)]/80 px-4 py-3 text-[var(--on-surface)] placeholder:text-[var(--outline)] outline-none transition focus:border-[var(--primary)] focus:ring-1 focus:ring-[var(--primary)]"
                />
              </div>
              <div>
                <p className="mb-3 text-sm font-medium text-[var(--on-surface-variant)]">Firm type</p>
                <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
                  {FIRM_TYPES.map((opt) => {
                    const selected = firmType === opt.value;
                    return (
                      <button
                        key={opt.value}
                        aria-pressed={selected}
                        type="button"
                        onClick={() => setFirmType(opt.value)}
                        className={`flex items-start gap-3 rounded-xl border p-4 text-left transition ${
                          selected
                            ? 'border-[var(--primary)]/60 bg-[var(--surface)]'
                            : 'border-[var(--outline-variant)] bg-[var(--surface)]/50 hover:border-[var(--primary)]/40'
                        }`}
                      >
                        <span className="text-2xl leading-none" aria-hidden>
                          {opt.emoji}
                        </span>
                        <span className="text-sm font-medium text-[var(--on-surface)]">{opt.label}</span>
                      </button>
                    );
                  })}
                </div>
              </div>
            </div>
          ) : null}

          {step === 2 ? (
            <div className="space-y-6 animate-in">
              <div>
                <label htmlFor="initial-capital" className="mb-2 flex items-center gap-2 text-sm font-medium text-[var(--on-surface-variant)]">
                  <Wallet className="h-4 w-4 text-[var(--primary)]" aria-hidden />
                  Initial capital (USD)
                </label>
                <input
                  type="number"
                  min={1}
                  step="1000"
                  id="initial-capital"
                  value={initialCapital}
                  onChange={(e) => setInitialCapital(e.target.value)}
                  placeholder="1000000"
                  className="w-full rounded-xl border border-[var(--outline-variant)] bg-[var(--surface)]/80 px-4 py-3 font-mono text-[var(--on-surface)] placeholder:text-[var(--outline)] outline-none transition focus:border-[var(--primary)] focus:ring-1 focus:ring-[var(--primary)]"
                />
                {!capitalValid && initialCapital !== '' ? (
                  <p className="mt-1.5 text-xs text-red-400">Enter a positive number</p>
                ) : null}
              </div>
              <div>
                <p className="mb-3 flex items-center gap-2 text-sm font-medium text-[var(--on-surface-variant)]">
                  <Shield className="h-4 w-4 text-[var(--primary)]" aria-hidden />
                  Risk appetite
                </p>
                <div className="flex flex-col gap-2">
                  {RISK_LEVELS.map((r) => {
                    const selected = riskAppetite === r.value;
                    return (
                      <button
                        key={r.value}
                        aria-pressed={selected}
                        type="button"
                        onClick={() => setRiskAppetite(r.value)}
                        className={`flex w-full items-center justify-between rounded-xl border px-4 py-3 text-left transition ${
                          selected
                            ? 'border-[var(--primary)]/60 bg-[var(--surface)]'
                            : 'border-[var(--outline-variant)] bg-[var(--surface)]/50 hover:border-[var(--primary)]/40'
                        }`}
                      >
                        <span className="font-medium text-[var(--on-surface)]">{r.label}</span>
                        <span className="text-xs text-[var(--outline)]">{r.hint}</span>
                      </button>
                    );
                  })}
                </div>
              </div>
            </div>
          ) : null}

          {step === 3 ? (
            <div className="space-y-5 animate-in">
              <div className="flex items-center gap-2 text-[var(--on-surface-variant)]">
                <CheckCircle2 className="h-5 w-5 text-[var(--primary)]" aria-hidden />
                <span className="text-sm font-medium">Review your setup</span>
              </div>
              <dl className="space-y-3 rounded-xl border border-[var(--outline-variant)] bg-[var(--surface)]/60 p-4">
                <div className="flex justify-between gap-4 text-sm">
                  <dt className="text-[var(--outline)]">Firm name</dt>
                  <dd className="text-right font-medium text-[var(--on-surface)]">{firmName.trim() || '—'}</dd>
                </div>
                <div className="flex justify-between gap-4 text-sm">
                  <dt className="text-[var(--outline)]">Firm type</dt>
                  <dd className="text-right font-medium text-[var(--on-surface)]">{firmTypeLabel}</dd>
                </div>
                <div className="flex justify-between gap-4 text-sm">
                  <dt className="text-[var(--outline)]">Initial capital</dt>
                  <dd className="text-right font-mono font-medium text-[var(--on-surface)]">
                    {capitalValid
                      ? new Intl.NumberFormat('en-US', {
                          style: 'currency',
                          currency: 'USD',
                          maximumFractionDigits: 0,
                        }).format(capitalNum)
                      : '—'}
                  </dd>
                </div>
                <div className="flex justify-between gap-4 text-sm">
                  <dt className="text-[var(--outline)]">Risk appetite</dt>
                  <dd className="text-right font-medium text-[var(--on-surface)]">{riskLabel}</dd>
                </div>
              </dl>
            </div>
          ) : null}

          <div className="mt-8 flex flex-wrap items-center justify-between gap-3 border-t border-[var(--outline-variant)] pt-6">
            {step > 1 ? (
              <button
                type="button"
                onClick={goBack}
                disabled={isSubmitting}
                className="inline-flex items-center gap-1 rounded-xl border border-[var(--outline-variant)] bg-transparent px-4 py-2.5 text-sm font-medium text-[var(--on-surface-variant)] transition hover:border-[var(--primary)]/50 hover:text-[var(--on-surface)] disabled:opacity-50"
              >
                <ChevronLeft className="h-4 w-4" aria-hidden />
                Back
              </button>
            ) : (
              <span />
            )}

            {step < 3 ? (
              <button
                type="button"
                onClick={goNext}
                disabled={(step === 1 && !canAdvance1) || (step === 2 && !canAdvance2)}
                className="ml-auto inline-flex items-center gap-1 rounded-xl bg-[var(--primary)] px-5 py-2.5 text-sm font-semibold text-[var(--on-primary)] transition hover:brightness-110 disabled:cursor-not-allowed disabled:opacity-50"
              >
                Continue
                <ChevronRight className="h-4 w-4" aria-hidden />
              </button>
            ) : (
              <button
                type="button"
                onClick={() => void handleSubmit()}
                disabled={isSubmitting || !canAdvance1 || !canAdvance2}
                className="ml-auto inline-flex items-center gap-2 rounded-xl bg-[var(--primary)] px-5 py-2.5 text-sm font-semibold text-[var(--on-primary)] transition hover:brightness-110 disabled:cursor-not-allowed disabled:opacity-50"
              >
                {isSubmitting ? (
                  <>
                    <Loader2 className="h-4 w-4 animate-spin" aria-hidden />
                    Setting up…
                  </>
                ) : (
                  'Complete setup'
                )}
              </button>
            )}
          </div>
        </div>
      </div>
    </div>
  );
}
