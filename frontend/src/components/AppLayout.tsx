import React from 'react';
import { NavLink, Outlet } from 'react-router-dom';
import {
  Activity,
  CheckSquare,
  FileText,
  LayoutDashboard,
  LogOut,
  SquareTerminal,
  Shield,
  Sliders,
  Wrench,
} from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { StatusBadge } from './StatusBadge';

export const AppLayout: React.FC = () => {
  const { user, logout } = useAuth();

  if (!user) {
    return null;
  }

  const navItems = [
    { to: '/', label: 'Overview', icon: LayoutDashboard, end: true },
    { to: '/playground', label: 'AI Playground', icon: SquareTerminal },
    { to: '/approvals', label: 'Approvals', icon: CheckSquare },
    { to: '/executions', label: 'Executions', icon: Activity },
    { to: '/tools', label: 'Tools', icon: Wrench },
    { to: '/policies', label: 'Policies', icon: Sliders },
    { to: '/audit', label: 'Audit Logs', icon: FileText },
  ];

  return (
    <div className="app-shell">
      <aside className="sidebar">
        <div className="sidebar-brand">
          <div className="brand-mark">
            <Shield size={16} />
          </div>
          <div>
            <div className="brand-title">ToolHarness</div>
            <div className="brand-sub">Action &amp; Policy Control</div>
          </div>
        </div>

        <nav className="sidebar-nav">
          {navItems.map((item) => {
            const Icon = item.icon;
            return (
              <NavLink
                key={item.to}
                to={item.to}
                end={item.end}
                className={({ isActive }) => `nav-link ${isActive ? 'active' : ''}`}
              >
                <Icon size={16} />
                <span>{item.label}</span>
              </NavLink>
            );
          })}
        </nav>

        <div style={{ padding: '12px 14px', borderTop: '1px solid var(--border)', fontSize: '12px', color: 'var(--text-dim)' }}>
          <div>Tenant Isolation Active</div>
          <div className="mono" style={{ color: 'var(--text-muted)', marginTop: 2 }}>{user.tenantSlug}</div>
        </div>
      </aside>

      <div className="main-area">
        <header className="topbar">
          <div className="topbar-left">
            <span className="tenant-pill">{user.tenantName}</span>
            <span style={{ color: 'var(--text-dim)', fontSize: 12 }}>
              Control Plane Console
            </span>
          </div>

          <div className="topbar-right">
            <div style={{ textAlign: 'right' }}>
              <div style={{ fontSize: 13, fontWeight: 500 }}>{user.fullName}</div>
              <div style={{ fontSize: 11, color: 'var(--text-muted)' }}>{user.email}</div>
            </div>
            <StatusBadge value={user.role} />
            <button className="btn btn-sm" onClick={logout} title="Sign out">
              <LogOut size={14} />
              <span>Sign out</span>
            </button>
          </div>
        </header>

        <main className="page-content">
          <Outlet />
        </main>
      </div>
    </div>
  );
};
