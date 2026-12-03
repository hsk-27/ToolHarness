import React, { useEffect, useState } from 'react';
import { api, ApiError } from '../api/client';
import { formatTimestamp, JsonBlock } from '../components/JsonBlock';
import { StatusBadge } from '../components/StatusBadge';
import { useAuth } from '../context/AuthContext';
import type { ApprovalRequest, ApprovalStatus } from '../types/api';

export const ApprovalsPage: React.FC = () => {
  const { user } = useAuth();
  const [statusFilter, setStatusFilter] = useState<ApprovalStatus | ''>('PENDING');
  const [approvals, setApprovals] = useState<ApprovalRequest[]>([]);
  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [selected, setSelected] = useState<ApprovalRequest | null>(null);
  const [comment, setComment] = useState('');
  const [confirmAction, setConfirmAction] = useState<'APPROVE' | 'REJECT' | null>(null);
  const [processing, setProcessing] = useState(false);

  const loadApprovals = async (targetPage = page, targetStatus = statusFilter) => {
    setLoading(true);
    setError(null);
    try {
      const res = await api.approvals.list(targetStatus, targetPage, 20);
      setApprovals(res.content);
      setTotalPages(res.totalPages);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to load approvals');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadApprovals(page, statusFilter);
  }, [page, statusFilter]);

  const openApproval = async (id: string) => {
    setError(null);
    try {
      const detail = await api.approvals.get(id);
      setSelected(detail);
      setComment('');
      setConfirmAction(null);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to load approval details');
    }
  };

  const handleDecision = async () => {
    if (!selected || !confirmAction) return;
    setProcessing(true);
    setError(null);
    try {
      const updated =
        confirmAction === 'APPROVE'
          ? await api.approvals.approve(selected.id, comment)
          : await api.approvals.reject(selected.id, comment);
      setSelected(updated);
      setConfirmAction(null);
      await loadApprovals(page, statusFilter);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Approval action failed');
      setConfirmAction(null);
      await loadApprovals(page, statusFilter);
    } finally {
      setProcessing(false);
    }
  };

  const canApproveSelected =
    !!user?.hasApprovalAuthority &&
    selected?.status === 'PENDING' &&
    selected?.requestingUserId !== user?.id;

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">Human Approval Inbox</h1>
          <p className="page-subtitle">
            Review immutable action snapshots, verify SHA-256 hashes, and authorize or reject high-risk actions.
          </p>
        </div>
        <button className="btn btn-sm" onClick={() => loadApprovals()}>Refresh</button>
      </div>

      <div className="filters-row">
        {(['PENDING', 'APPROVED', 'REJECTED', 'EXPIRED', ''] as const).map((s) => (
          <button
            key={s || 'ALL'}
            className={`btn btn-sm ${statusFilter === s ? 'btn-primary' : ''}`}
            onClick={() => {
              setPage(0);
              setStatusFilter(s);
            }}
          >
            {s || 'All'}
          </button>
        ))}
      </div>

      {error && <div className="alert alert-error">{error}</div>}

      <div className="card">
        {loading ? (
          <div>Loading approval requests...</div>
        ) : approvals.length === 0 ? (
          <div className="empty-state">No approval requests match the selected filter.</div>
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Tool</th>
                  <th>Action Description</th>
                  <th>Requester</th>
                  <th>Risk</th>
                  <th>Policy Ver</th>
                  <th>Status</th>
                  <th>Exec Status</th>
                  <th>Created</th>
                  <th></th>
                </tr>
              </thead>
              <tbody>
                {approvals.map((a) => (
                  <tr key={a.id}>
                    <td className="mono">{a.toolName}</td>
                    <td style={{ maxWidth: 280 }}>{a.actionDescription}</td>
                    <td style={{ fontSize: 12 }}>{a.requestingUsername}</td>
                    <td><StatusBadge value={a.riskLevel} /></td>
                    <td className="mono">v{a.policyVersion}</td>
                    <td><StatusBadge value={a.status} /></td>
                    <td><StatusBadge value={a.executionStatus} /></td>
                    <td style={{ fontSize: 12, color: 'var(--text-muted)' }}>{formatTimestamp(a.createdAt)}</td>
                    <td>
                      <button className="btn btn-sm" onClick={() => openApproval(a.id)}>
                        Inspect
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
                <h2 style={{ margin: 0, fontSize: 16 }}>Approval Snapshot Inspection</h2>
                <div className="mono" style={{ color: 'var(--text-muted)', marginTop: 2 }}>{selected.id}</div>
              </div>
              <button className="btn btn-sm" onClick={() => setSelected(null)}>Close</button>
            </div>

            <div style={{ display: 'grid', gap: 12 }}>
              <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap', alignItems: 'center' }}>
                <span className="mono" style={{ fontWeight: 600 }}>{selected.toolName}</span>
                <StatusBadge value={selected.riskLevel} />
                <StatusBadge value={selected.status} />
                <StatusBadge value={selected.executionStatus} />
                <span className="badge badge-neutral">Policy v{selected.policyVersion}</span>
              </div>

              <div>
                <div className="form-label">Action Description</div>
                <div>{selected.actionDescription}</div>
              </div>

              <div>
                <div className="form-label">Requester &amp; Timestamps</div>
                <div style={{ fontSize: 12, color: 'var(--text-muted)' }}>
                  Requested by {selected.requestingUsername} at {formatTimestamp(selected.createdAt)}
                  {selected.reviewerUsername && (
                    <> · Reviewed by {selected.reviewerUsername} at {formatTimestamp(selected.reviewedAt)}</>
                  )}
                </div>
              </div>

              <div>
                <div className="form-label">Immutable Snapshot SHA-256 Hash</div>
                <div className="code-block">{selected.snapshotHash}</div>
              </div>

              <div>
                <div className="form-label">Immutable Snapshot Payload (Read-Only)</div>
                <JsonBlock raw={selected.snapshotPayload} />
              </div>

              {selected.executionResultJson && (
                <div>
                  <div className="form-label">Execution Result</div>
                  <JsonBlock raw={selected.executionResultJson} />
                </div>
              )}

              {selected.executionErrorMessage && (
                <div className="alert alert-error">{selected.executionErrorMessage}</div>
              )}

              {selected.reviewComment && (
                <div>
                  <div className="form-label">Review Comment</div>
                  <div className="code-block">{selected.reviewComment}</div>
                </div>
              )}

              {selected.status === 'PENDING' && (
                <div style={{ borderTop: '1px solid var(--border)', paddingTop: 12 }}>
                  {!user?.hasApprovalAuthority ? (
                    <div className="alert alert-info">
                      Your role ({user?.role}) does not hold approval authority. An APPROVER or ADMIN must review this request.
                    </div>
                  ) : selected.requestingUserId === user?.id ? (
                    <div className="alert alert-info">
                      Self-approval is prohibited by default. Another authorized approver must authorize this request.
                    </div>
                  ) : null}

                  <div className="form-group">
                    <label className="form-label">Review Comment (optional)</label>
                    <input
                      className="input"
                      value={comment}
                      onChange={(e) => setComment(e.target.value)}
                      placeholder="Add justification or audit note..."
                      disabled={!canApproveSelected || processing}
                    />
                  </div>

                  {!confirmAction ? (
                    <div style={{ display: 'flex', gap: 10 }}>
                      <button
                        className="btn btn-success"
                        disabled={!canApproveSelected || processing}
                        onClick={() => setConfirmAction('APPROVE')}
                      >
                        Approve &amp; Execute Snapshot
                      </button>
                      <button
                        className="btn btn-danger"
                        disabled={!user?.hasApprovalAuthority || processing}
                        onClick={() => setConfirmAction('REJECT')}
                      >
                        Reject Request
                      </button>
                    </div>
                  ) : (
                    <div className="alert alert-info" style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 10, flexWrap: 'wrap' }}>
                      <span>
                        Confirm <strong>{confirmAction}</strong> on immutable snapshot for <span className="mono">{selected.toolName}</span>?
                      </span>
                      <div style={{ display: 'flex', gap: 8 }}>
                        <button className="btn btn-sm" disabled={processing} onClick={() => setConfirmAction(null)}>
                          Cancel
                        </button>
                        <button
                          className={`btn btn-sm ${confirmAction === 'APPROVE' ? 'btn-success' : 'btn-danger'}`}
                          disabled={processing}
                          onClick={handleDecision}
                        >
                          {processing ? 'Processing...' : `Confirm ${confirmAction}`}
                        </button>
                      </div>
                    </div>
                  )}
                </div>
              )}
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
