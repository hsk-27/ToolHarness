import React, { useEffect, useState } from 'react';
import { api, ApiError } from '../api/client';
import { formatTimestamp, JsonBlock } from '../components/JsonBlock';
import { StatusBadge } from '../components/StatusBadge';
import type { AuditEvent } from '../types/api';

const EVENT_TYPES = [
  'USER_LOGIN',
  'AUTH_FAILURE',
  'TOOL_PROPOSAL_RECEIVED',
  'TOOL_VALIDATION_FAILED',
  'POLICY_EVALUATED',
  'POLICY_DECISION_ALLOW',
  'POLICY_DECISION_DENY',
  'POLICY_DECISION_REQUIRE_APPROVAL',
  'APPROVAL_REQUESTED',
  'APPROVAL_GRANTED',
  'APPROVAL_REJECTED',
  'APPROVAL_STALE_POLICY',
  'EXECUTION_STARTED',
  'EXECUTION_SUCCEEDED',
  'EXECUTION_FAILED',
  'TOOL_STATUS_CHANGED',
  'TOOL_UPDATED',
  'POLICY_CREATED',
  'POLICY_UPDATED',
  'POLICY_STATUS_CHANGED',
];

export const AuditLogsPage: React.FC = () => {
  const [events, setEvents] = useState<AuditEvent[]>([]);
  const [actor, setActor] = useState('');
  const [eventType, setEventType] = useState('');
  const [toolName, setToolName] = useState('');
  const [executionId, setExecutionId] = useState('');
  const [decision, setDecision] = useState('');
  const [fromDate, setFromDate] = useState('');
  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [selected, setSelected] = useState<AuditEvent | null>(null);

  const loadEvents = async (targetPage = page) => {
    setLoading(true);
    setError(null);
    try {
      const fromIso = fromDate ? new Date(fromDate).toISOString() : undefined;
      const res = await api.audit.list({
        actor,
        eventType,
        toolName,
        executionId: executionId.trim() || undefined,
        decision,
        from: fromIso,
        page: targetPage,
        size: 25,
      });
      setEvents(res.content);
      setTotalPages(res.totalPages);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to load audit events');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadEvents(page);
  }, [page]);

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">Audit Logs</h1>
          <p className="page-subtitle">
            Append-only application audit trail covering authentication, proposals, validations, policy decisions, approvals, and executions.
          </p>
        </div>
        <button className="btn btn-sm" onClick={() => loadEvents(page)}>Refresh</button>
      </div>

      <div className="filters-row">
        <input className="input" placeholder="Actor email..." value={actor} onChange={(e) => setActor(e.target.value)} />
        <select className="select" value={eventType} onChange={(e) => setEventType(e.target.value)}>
          <option value="">All Event Types</option>
          {EVENT_TYPES.map((et) => (
            <option key={et} value={et}>{et}</option>
          ))}
        </select>
        <input className="input" placeholder="Tool name..." value={toolName} onChange={(e) => setToolName(e.target.value)} />
        <input className="input" placeholder="Execution UUID..." value={executionId} onChange={(e) => setExecutionId(e.target.value)} />
        <select className="select" value={decision} onChange={(e) => setDecision(e.target.value)}>
          <option value="">All Decisions</option>
          <option value="ALLOW">ALLOW</option>
          <option value="REQUIRE_APPROVAL">REQUIRE_APPROVAL</option>
          <option value="DENY">DENY</option>
        </select>
        <input className="input" type="date" value={fromDate} onChange={(e) => setFromDate(e.target.value)} title="From date" />
        <button
          className="btn btn-sm btn-primary"
          onClick={() => {
            setPage(0);
            loadEvents(0);
          }}
        >
          Filter
        </button>
      </div>

      {error && <div className="alert alert-error">{error}</div>}

      <div className="card">
        {loading ? (
          <div>Loading audit events...</div>
        ) : events.length === 0 ? (
          <div className="empty-state">No audit events match the selected filters.</div>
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
                  <th></th>
                </tr>
              </thead>
              <tbody>
                {events.map((ev) => (
                  <tr key={ev.id}>
                    <td className="mono">{ev.eventType}</td>
                    <td style={{ fontSize: 12 }}>{ev.actorUsername || '—'}</td>
                    <td className="mono">{ev.toolName || '—'}</td>
                    <td><StatusBadge value={ev.decision} /></td>
                    <td>{ev.description}</td>
                    <td style={{ fontSize: 12, color: 'var(--text-muted)' }}>{formatTimestamp(ev.createdAt)}</td>
                    <td>
                      <button className="btn btn-sm" onClick={() => setSelected(ev)}>Details</button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}

        {totalPages > 1 && (
          <div className="pagination-bar">
            <span>Page {page + 1} of {totalPages}</span>
            <div style={{ display: 'flex', gap: 8 }}>
              <button className="btn btn-sm" disabled={page <= 0} onClick={() => setPage((p) => p - 1)}>Prev</button>
              <button className="btn btn-sm" disabled={page + 1 >= totalPages} onClick={() => setPage((p) => p + 1)}>Next</button>
            </div>
          </div>
        )}
      </div>

      {selected && (
        <div className="modal-backdrop" onClick={() => setSelected(null)}>
          <div className="modal-panel" onClick={(e) => e.stopPropagation()}>
            <div className="modal-header">
              <div>
                <h2 style={{ margin: 0, fontSize: 16 }}>{selected.eventType}</h2>
                <div className="mono" style={{ color: 'var(--text-muted)' }}>{selected.id}</div>
              </div>
              <button className="btn btn-sm" onClick={() => setSelected(null)}>Close</button>
            </div>
            <div style={{ display: 'grid', gap: 10 }}>
              <div><span className="form-label">Actor</span>{selected.actorUsername || '—'}</div>
              <div><span className="form-label">Description</span>{selected.description}</div>
              <div className="mono">
                Execution: {selected.executionId || '—'} · Approval: {selected.approvalId || '—'} · Tool: {selected.toolName || '—'}
              </div>
              <div>
                <span className="form-label">Safe Metadata</span>
                <JsonBlock raw={selected.metadataJson} />
              </div>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
