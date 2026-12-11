import { useState } from 'react';
import { Navigate, useLocation } from 'react-router-dom';
import { Loader2, ArrowRight, ArrowUpRight } from 'lucide-react';
import { Brand } from '@/components/layout/Sidebar';
import { Link } from 'react-router-dom';
import { useAuthStore } from '@/stores/authStore';

type Tab = 'login' | 'register';

export function AuthPage() {
  const returnTo = useLocation().state?.returnTo;
  const { login, register, error, isLoading, isAuthenticated, clearError } = useAuthStore();
  const [tab, setTab] = useState<Tab>('login');
  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');

  if (isAuthenticated) {
    return <Navigate to={typeof returnTo === 'string' && /^\/[a-z-]+$/.test(returnTo) && returnTo !== '/auth' ? returnTo : '/dashboard'} replace />;
  }

  const switchTab = (next: Tab) => {
    clearError();
    setTab(next);
  };

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (tab === 'login') {
      void login(email.trim(), password);
    } else {
      void register(name.trim(), email.trim(), password);
    }
  };

  return (
    <main className="auth-workspace">
      <div className="auth-sheet">
        <Brand/>
        <h1>{tab === 'login' ? 'Welcome back' : 'Create an account'}</h1>
        <p>Access your QuantEdge trading workspace.</p>
        <div className="auth-switch" role="group" aria-label="Account access">
          <button type="button" aria-pressed={tab === 'login'} onClick={() => switchTab('login')}>Sign in</button>
          <button type="button" aria-pressed={tab === 'register'} onClick={() => switchTab('register')}>Register</button>
        </div>
        {error && <p className="desk-notice" role="alert">{error}</p>}
        <form onSubmit={handleSubmit}>
          {tab === 'register' && <label>Name<input autoComplete="name" value={name} onChange={e=>setName(e.target.value)} required/></label>}
          <label>Email<input type="email" autoComplete="email" value={email} onChange={e=>setEmail(e.target.value)} required/></label>
          <label>Password<input type="password" autoComplete={tab === 'login' ? 'current-password' : 'new-password'} value={password} onChange={e=>setPassword(e.target.value)} minLength={6} required/></label>
          <button className="auth-submit" disabled={isLoading}>{isLoading ? <><Loader2 className="animate-spin" size={16}/>Please wait</> : <>{tab === 'login' ? 'Sign in' : 'Create account'}<ArrowRight size={16}/></>}</button>
        </form>
        <Link className="desk-inline-link" to="/dashboard">View public research<ArrowUpRight size={15}/></Link>
      </div>
    </main>
  );
}
