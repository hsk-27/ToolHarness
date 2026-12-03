import React, { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { api, ApiError } from '../api/client';
import { formatTimestamp } from '../components/JsonBlock';
import { StatusBadge } from '../components/StatusBadge';
import type { DashboardRecentActivity, DashboardSummary } from '../types/api';

export const OverviewPage: React.FC = () => {
  const [summary, setSummary] = useState<DashboardSummary | null>(null);
  const [activity, setActivity] = useState<DashboardRecentActivity | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const loadData = async () => {
    setLoading(true);
    setError(null);
    try {
      const [s, a] = await Promise.all([api.dashboard.summary(), api.dashboard.recentActivity()]);
      setSummary(s);
      setActivity(a);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to load dashboard overview');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadData();
  }, []);

  if (loading) {
    return <div className="card">Loading tenant metrics...</div>;
  }

  if (error) {
    return (
      <div className="alert alert-error">
        {error}{' '}
        <button className="btn btn-sm" onClick={loadData} style={{ marginLeft: 10 }}>
          Retry
        </button>
      </div>
    );
  }

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">Operational Overview</h1>
          <p className="page-subtitle">
            Real-time tenant execution metrics, policy enforcement outcomes, and audit activity.
          </p>
        </div>
        <button className="btn btn-sm" onClick={loadData}>Refresh</button>
      </div>

      {summary && (
        <div className="metrics-grid">
          <div className="metric-card">
            <div className="metric-label">Total Executions</div>
            <div className="metric-value">{summary.totalExecutions}</div>
          </div>
          <div className="metric-card">
            <div className="metric-label">Succeeded</div>
            <div className="metric-value" style={{ color: 'var(--success)' }}>{summary.succeededExecutions}</div>
          </div>
          <div className="metric-card">
            <div className="metric-label">Pending Approvals</div>
            <div className="metric-value" style={{ color: 'var(--warning)' }}>{summary.pendingApprovals}</div>
          </div>
          <div className="metric-card">
            <div className="metric-label">Denied Actions</div>
            <div className="metric-value" style={{ color: 'var(--danger)' }}>{summary.deniedExecutions}</div>
          </div>
          <div className="metric-card">
            <div className="metric-label">Failed / Rejected</div>
            <div className="metric-value">{summary.failedExecutions + summary.rejectedExecutions}</div>
          </div>
          <div className="metric-card">
            <div className="metric-label">Active Tools / Policies</div>
            <div className="metric-value">{summary.enabledTools}/{summary.totalTools} · {summary.enabledPolicies}</div>
          </div>
        </div>
      )}

      <div className="two-col-grid" style={{ marginBottom: 16 }}>
        <div className="card">
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 12 }}>
            <h2 className="card-title" style={{ margin: 0 }}>Recent Executions</h2>
            <Link to="/executions" style={{ fontSize: 12 }}>View all</Link>
          </div>
          {!activity || activity.recentExecutions.length === 0 ? (
            <div className="empty-state">No executions recorded yet. Try the AI Playground.</div>
          ) : (
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>Tool</th>
                    <th>Decision</th>
                    <th>Status</th>
                    <th>Actor</th>
                    <th>Time</th>
                  </tr>
                </thead>
                <tbody>
                  {activity.recentExecutions.map((exec) => (
                    <tr key={exec.id}>
                      <td className="mono">{exec.toolName}</td>
                      <td><StatusBadge value={exec.policyDecision} /></td>
                      <td><StatusBadge value={exec.status} /></td>
                      <td style={{ fontSize: 12 }}>{exec.requestingUsername}</td>
                      <td style={{ fontSize: 12, color: 'var(--text-muted)' }}>{formatTimestamp(exec.createdAt)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>

        <div className="card">
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 12 }}>
            <h2 className="card-title" style={{ margin: 0 }}>Tool Usage Summary</h2>
            <Link to="/tools" style={{ fontSize: 12 }}>Manage tools</Link>
          </div>
          {!summary || summary.toolUsage.length === 0 ? (
            <div className="empty-state">No tool usage recorded yet.</div>
          ) : (
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>Registered Tool</th>
                    <th>Executions</th>
                  </tr>
                </thead>
                <tbody>
                  {summary.toolUsage.map((item) => (
                    <tr key={item.toolName}>
                      <td className="mono">{item.toolName}</td>
                      <td className="mono">{item.executionCount}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      </div>

      <div className="card">
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 12 }}>
          <h2 className="card-title" style={{ margin: 0 }}>Recent Audit Events</h2>
          <Link to="/audit" style={{ fontSize: 12 }}>Inspect audit trail</Link>
        </div>
        {!activity || activity.recentAuditEvents.length === 0 ? (
          <div className="empty-state">No audit events recorded yet.</div>
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Event Type</th>
                  <th>Actor</th>
                  <th>Tool</th>
                  <th>Decision</th>
                  <th>Description</th>
                  <th>Timestamp</th>
                </tr>
              </thead>
              <tbody>
                {activity.recentAuditEvents.map((ev) => (
                  <tr key={ev.id}>
                    <td className="mono">{ev.eventType}</td>
                    <td style={{ fontSize: 12 }}>{ev.actorUsername || '—'}</td>
                    <td className="mono">{ev.toolName || '—'}</td>
                    <td><StatusBadge value={ev.decision} /></td>
                    <td style={{ fontSize: 13 }}>{ev.description}</td>
                    <td style={{ fontSize: 12, color: 'var(--text-muted)' }}>{formatTimestamp(ev.createdAt)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </div>
  );
};
