import { NavLink, Link, useLocation } from 'react-router-dom';
import { PanelLeftClose, PanelLeftOpen, LogIn, LogOut } from 'lucide-react';
import { MaterialIcon } from '@/components/ui/MaterialIcon';
import { useAuthStore } from '@/stores/authStore';
import { navGroups, navItems } from './navigation';

export function Brand({ compact = false }: { compact?: boolean }) {
  return <Link className="desk-brand" to="/dashboard" aria-label="QuantEdge dashboard">
    <span className="desk-mark" aria-hidden="true"><i /><i /><i /></span>
    {!compact && <span>Quant<span className="brand-edge">Edge</span></span>}
  </Link>;
}

export default function Sidebar({ collapsed, onToggle }: { collapsed: boolean; onToggle: () => void }) {
  const { user, isAuthenticated, logout } = useAuthStore();
  const { pathname } = useLocation();
  return <aside className="desk-rail">
    <div className="rail-brand"><Brand compact={collapsed} /></div>
    <nav aria-label="Workspace navigation" className="rail-nav">
      {navGroups.map(group => <div className="rail-group" key={group}>
        {!collapsed && <h2>{group}</h2>}
        {navItems.filter(item => item.group === group).map(item =>
          <NavLink key={item.path} to={item.path === '/dashboard' && pathname === '/' ? '/' : item.path} end aria-label={item.label} title={collapsed ? item.label : undefined}
            className={({isActive}) => isActive ? 'rail-link active' : 'rail-link'}>
            <MaterialIcon name={item.icon} size={19} />{!collapsed && <span>{item.label}</span>}
          </NavLink>)}
      </div>)}
    </nav>
    <div className="rail-footer">
      {isAuthenticated ? <div className="rail-account">
        {!collapsed && <div className="account-info"><b>{user?.name || 'Workspace account'}</b><small>{user?.email}</small></div>}
        <button onClick={logout} aria-label="Sign out" title="Sign out"><LogOut size={17} /></button>
      </div> : <Link className="rail-link" to="/auth" aria-label="Sign in"><LogIn size={17}/>{!collapsed && 'Sign in'}</Link>}
      <button className="rail-collapse" onClick={onToggle} aria-label={collapsed ? 'Expand navigation' : 'Collapse navigation'}>
        {collapsed ? <PanelLeftOpen size={17}/> : <><PanelLeftClose size={17}/>Collapse sidebar</>}
      </button>
    </div>
  </aside>;
}
