import React, { useEffect, useState } from 'react';
import { api, ApiError } from '../api/client';
import { formatTimestamp, JsonBlock } from '../components/JsonBlock';
import { StatusBadge } from '../components/StatusBadge';
import type { AuditEvent, Execution, ExecutionStatus, PolicyDecisionType } from '../types/api';

export const ExecutionsPage: React.FC = () => {
  const [executions, setExecutions] = useState<Execution[]>([]);
  const [status, setStatus] = useState<ExecutionStatus | ''>('');
  const [decision, setDecision] = useState<PolicyDecisionType | ''>('');
  const [search, setSearch] = useState('');
  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [selected, setSelected] = useState<Execution | null>(null);
  const [events, setEvents] = useState<AuditEvent[]>([]);

  const loadExecutions = async () => {
    setLoading(true);
    setError(null);
    try {
      const res = await api.executions.list({ status, decision, search, page, size: 20 });
      setExecutions(res.content);
      setTotalPages(res.totalPages);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to load executions');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadExecutions();
  }, [status, decision, page]);

  const inspectExecution = async (exec: Execution) => {
    setSelected(exec);
    try {
      const ev = await api.executions.events(exec.id);
      setEvents(ev);
    } catch {
      setEvents([]);
    }
  };

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">Execution History</h1>
          <p className="page-subtitle">
            Durable record of every proposed tool call, schema validation, policy decision, and execution result.
          </p>
        </div>
        <button className="btn btn-sm" onClick={loadExecutions}>Refresh</button>
      </div>

      <div className="filters-row">
        <input
          className="input"
          placeholder="Search tool or arguments..."
          value={search}
          onChange={(e) => setSearch(e.target.value)}
          onKeyDown={(e) => {
            if (e.key === 'Enter') {
              setPage(0);
              loadExecutions();
            }
          }}
        />
        <select
          className="select"
          value={decision}
          onChange={(e) => {
            setPage(0);
            setDecision(e.target.value as PolicyDecisionType | '');
          }}
        >
          <option value="">All Decisions</option>
          <option value="ALLOW">ALLOW</option>
          <option value="REQUIRE_APPROVAL">REQUIRE_APPROVAL</option>
          <option value="DENY">DENY</option>
        </select>
        <select
          className="select"
          value={status}
          onChange={(e) => {
            setPage(0);
            setStatus(e.target.value as ExecutionStatus | '');
          }}
        >
          <option value="">All Statuses</option>
          <option value="SUCCEEDED">SUCCEEDED</option>
          <option value="PENDING_APPROVAL">PENDING_APPROVAL</option>
          <option value="DENIED">DENIED</option>
          <option value="REJECTED">REJECTED</option>
          <option value="FAILED">FAILED</option>
        </select>
        <button
          className="btn btn-sm"
          onClick={() => {
            setPage(0);
            loadExecutions();
          }}
        >
          Apply
        </button>
      </div>

      {error && <div className="alert alert-error">{error}</div>}

      <div className="card">
        {loading ? (
          <div>Loading executions...</div>
        ) : executions.length === 0 ? (
          <div className="empty-state">No executions found for the current filters.</div>
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Execution ID</th>
                  <th>Tool</th>
                  <th>Requester</th>
                  <th>Decision</th>
                  <th>Status</th>
                  <th>Created</th>
                  <th>Completed</th>
                  <th></th>
                </tr>
              </thead>
              <tbody>
                {executions.map((ex) => (
                  <tr key={ex.id}>
                    <td className="mono">{ex.id.slice(0, 8)}…</td>
                    <td className="mono">{ex.toolName}</td>
                    <td style={{ fontSize: 12 }}>{ex.requestingUsername}</td>
                    <td><StatusBadge value={ex.policyDecision} /></td>
                    <td><StatusBadge value={ex.status} /></td>
                    <td style={{ fontSize: 12, color: 'var(--text-muted)' }}>{formatTimestamp(ex.createdAt)}</td>
                    <td style={{ fontSize: 12, color: 'var(--text-muted)' }}>{formatTimestamp(ex.completedAt)}</td>
                    <td>
                      <button className="btn btn-sm" onClick={() => inspectExecution(ex)}>
                        Details
                      </button>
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
                <h2 style={{ margin: 0, fontSize: 16 }}>Execution Details</h2>
                <div className="mono" style={{ color: 'var(--text-muted)' }}>{selected.id}</div>
              </div>
              <button className="btn btn-sm" onClick={() => setSelected(null)}>Close</button>
            </div>

            <div style={{ display: 'grid', gap: 12 }}>
              <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap', alignItems: 'center' }}>
                <span className="mono" style={{ fontWeight: 600 }}>{selected.toolName}</span>
                <StatusBadge value={selected.policyDecision} />
                <StatusBadge value={selected.status} />
                {selected.policyVersion !== null && (
                  <span className="badge badge-neutral">Policy v{selected.policyVersion}</span>
                )}
              </div>

              {selected.policyDecisionReason && (
                <div>
                  <div className="form-label">Policy Decision Reason</div>
                  <div>{selected.policyDecisionReason}</div>
                </div>
              )}

              <div>
                <div className="form-label">Validated / Proposed Arguments</div>
                <JsonBlock raw={selected.validatedArgumentsJson || selected.proposedArgumentsJson} />
              </div>

              {selected.resultJson && (
                <div>
                  <div className="form-label">Execution Output</div>
                  <JsonBlock raw={selected.resultJson} />
                </div>
              )}

              {selected.errorMessage && (
                <div className="alert alert-error">
                  <strong>{selected.errorCode}:</strong> {selected.errorMessage}
                </div>
              )}

              <div>
                <div className="form-label">Audit Events ({events.length})</div>
                {events.length === 0 ? (
                  <div style={{ color: 'var(--text-muted)', fontSize: 12 }}>No audit events recorded.</div>
                ) : (
                  <div style={{ display: 'grid', gap: 6 }}>
                    {events.map((ev) => (
                      <div key={ev.id} className="code-block" style={{ fontSize: 11 }}>
                        [{formatTimestamp(ev.createdAt)}] {ev.eventType} — {ev.description}
                      </div>
                    ))}
                  </div>
                )}
              </div>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
