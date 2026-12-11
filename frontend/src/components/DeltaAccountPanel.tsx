import { useEffect, useState } from 'react';
import { api, type DeltaAccountStatus, type DeltaPortfolio } from '@/services/api';
import './deltaAccount.css';

export default function DeltaAccountPanel() {
  const [status, setStatus] = useState<DeltaAccountStatus>();
  const [snapshot, setSnapshot] = useState<DeltaPortfolio>();
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(true);

  useEffect(() => {
    let current = true;
    async function load() {
      try {
        const result = await api.deltaAccountStatus();
        if (!current) return;
        setStatus(result);
        if (result.linked) {
          const portfolio = await api.deltaPortfolio();
          if (current) setSnapshot(portfolio);
        }
      } catch (cause) {
        if (current) setError((cause as Error).message);
      } finally {
        if (current) setBusy(false);
      }
    }
    void load();
    return () => { current = false; };
  }, []);

  async function act(work: () => Promise<void>) {
    setBusy(true);
    setError('');
    try { await work(); }
    catch (cause) { setError((cause as Error).message); }
    finally { setBusy(false); }
  }

  function link(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = event.currentTarget;
    const fields = new FormData(form);
    form.reset();
    void act(async () => {
      const portfolio = await api.linkDeltaAccount(String(fields.get('key')), String(fields.get('secret')));
      setSnapshot(portfolio);
      setStatus(s => s && { ...s, linked: true });
    });
  }

  return <section className="qe-account" aria-labelledby="delta-account-title">
    <h2 id="delta-account-title">Delta Exchange India</h2>
    <p>Crypto derivatives wallet and open positions.</p>
    {error && <p role="alert">{error}</p>}
    {!status && !error && <p role="status">Checking account link…</p>}
    {status?.environment === 'disabled' && <p className="account-note">Account linking is off on this server. Paper trading is available independently.</p>}
    {status && status.environment !== 'disabled' && <>
      <span className="account-environment">{status.environment === 'testnet' ? 'Testnet' : 'Production'} · Account viewer</span>
      {!status.linked ? <form onSubmit={link}>
        <p>Use a Read Data key for this Delta environment. QuantEdge requests wallet balances and positions.</p>
        <label>API key<input type="password" name="key" autoComplete="off" maxLength={256} required /></label>
        <label>API secret<input type="password" name="secret" autoComplete="off" maxLength={256} required /></label>
        <button disabled={busy}>{busy ? 'Verifying…' : 'Verify and link account'}</button>
      </form> : <>
        <div className="account-actions">
          <button disabled={busy} onClick={() => void act(async () => { setSnapshot(await api.deltaPortfolio()); })}>Refresh portfolio</button>
          <button disabled={busy} onClick={() => void act(async () => {
            await api.unlinkDeltaAccount();
            setSnapshot(undefined);
            setStatus({ ...status, linked: false });
          })}>Unlink account</button>
        </div>
        {snapshot && <>
          <p>Last verified <time dateTime={snapshot.observedAt}>{new Date(snapshot.observedAt).toLocaleString()}</time></p>
          <h3>Wallet balances</h3>
          {snapshot.balances.length ? <div className="account-table"><table><thead><tr><th>Asset</th><th>Total</th><th>Available</th></tr></thead>
            <tbody>{snapshot.balances.map((b, i) => <tr key={i}><th>{b.asset ?? '—'}</th><td>{b.total ?? '—'}</td><td>{b.available ?? '—'}</td></tr>)}</tbody></table></div> : <p>No wallet balances reported.</p>}
          <h3>Open positions</h3>
          {snapshot.positions.length ? <div className="account-table"><table><thead><tr><th>Contract</th><th>Size</th><th>Entry price</th></tr></thead>
            <tbody>{snapshot.positions.map((p, i) => <tr key={i}><th>{p.product ?? '—'}</th><td>{p.contracts ?? '—'}</td><td>{p.entryPrice ?? '—'}</td></tr>)}</tbody></table></div> : <p>No open positions.</p>}
        </>}
      </>}
    </>}
  </section>;
}
