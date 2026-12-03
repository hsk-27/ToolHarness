import React, { useEffect, useState } from 'react';
import { api, ApiError } from '../api/client';
import { StatusBadge } from '../components/StatusBadge';
import { useAuth } from '../context/AuthContext';
import type { Policy, PolicyRuleType, RiskLevel, Role } from '../types/api';

const DEFAULT_CONFIG_BY_TYPE: Record<PolicyRuleType, string> = {
  APPROVAL_REQUIRED: '{"requireApproval":true}',
  MAX_AMOUNT: '{"maxAmount":1000.00,"requireApprovalAbove":0.00}',
  ROLE_ALLOWED: '{"allowedRoles":["ADMIN","OPERATOR"]}',
  RISK_THRESHOLD: '{"maxAutoApproveRisk":"MEDIUM","denyAtOrAboveRisk":"CRITICAL"}',
  TOOL_ENABLED: '{"enabled":true}',
  TOOL_PROHIBITED: '{"prohibited":true}',
};

export const PoliciesPage: React.FC = () => {
  const { user } = useAuth();
  const isAdmin = user?.role === 'ADMIN';

  const [policies, setPolicies] = useState<Policy[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [editPolicy, setEditPolicy] = useState<Policy | null>(null);
  const [showCreate, setShowCreate] = useState(false);

  const [name, setName] = useState('');
  const [description, setDescription] = useState('');
  const [priority, setPriority] = useState(100);
  const [ruleType, setRuleType] = useState<PolicyRuleType>('APPROVAL_REQUIRED');
  const [applicableToolName, setApplicableToolName] = useState('');
  const [applicableRole, setApplicableRole] = useState<Role | ''>('');
  const [riskLevel, setRiskLevel] = useState<RiskLevel | ''>('');
  const [configJson, setConfigJson] = useState(DEFAULT_CONFIG_BY_TYPE.APPROVAL_REQUIRED);
  const [saving, setSaving] = useState(false);

  const loadPolicies = async () => {
    setLoading(true);
    setError(null);
    try {
      const list = await api.policies.list();
      setPolicies(list);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to load policies');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadPolicies();
  }, []);

  const toggleStatus = async (p: Policy) => {
    if (!isAdmin) return;
    setError(null);
    try {
      const updated = await api.policies.setStatus(p.id, !p.enabled);
      setPolicies((prev) => prev.map((item) => (item.id === updated.id ? updated : item)));
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to toggle policy status');
    }
  };

  const openEdit = (p: Policy) => {
    setEditPolicy(p);
    setDescription(p.description);
    setPriority(p.priority);
    setApplicableToolName(p.applicableToolName || '');
    setApplicableRole(p.applicableRole || '');
    setRiskLevel(p.riskLevel || '');
    setConfigJson(p.configJson);
  };

  const openCreate = () => {
    setShowCreate(true);
    setName('');
    setDescription('');
    setPriority(60);
    setRuleType('APPROVAL_REQUIRED');
    setApplicableToolName('');
    setApplicableRole('');
    setRiskLevel('');
    setConfigJson(DEFAULT_CONFIG_BY_TYPE.APPROVAL_REQUIRED);
  };

  const handleSaveEdit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!editPolicy) return;
    try {
      JSON.parse(configJson);
    } catch {
      setError('Config JSON must be valid JSON.');
      return;
    }
    setSaving(true);
    setError(null);
    try {
      const updated = await api.policies.update(editPolicy.id, {
        description: description.trim(),
        priority: Number(priority),
        applicableToolName: applicableToolName.trim() || null,
        applicableRole: applicableRole || null,
        riskLevel: riskLevel || null,
        configJson,
      });
      setPolicies((prev) => prev.map((item) => (item.id === updated.id ? updated : item)));
      setEditPolicy(null);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to update policy');
    } finally {
      setSaving(false);
    }
  };

  const handleCreate = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      JSON.parse(configJson);
    } catch {
      setError('Config JSON must be valid JSON.');
      return;
    }
    setSaving(true);
    setError(null);
    try {
      const created = await api.policies.create({
        name: name.trim(),
        description: description.trim(),
        enabled: true,
        priority: Number(priority),
        ruleType,
        applicableToolName: applicableToolName.trim() || null,
        applicableRole: applicableRole || null,
        riskLevel: riskLevel || null,
        configJson,
      });
      setPolicies((prev) => [...prev, created].sort((a, b) => a.priority - b.priority));
      setShowCreate(false);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to create policy');
    } finally {
      setSaving(false);
    }
  };

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">Deterministic Policies</h1>
          <p className="page-subtitle">
            Backend policy rules evaluated deterministically in strict conservative precedence (denials override approvals and allows).
          </p>
        </div>
        <div style={{ display: 'flex', gap: 8 }}>
          <button className="btn btn-sm" onClick={loadPolicies}>Refresh</button>
          {isAdmin && (
            <button className="btn btn-sm btn-primary" onClick={openCreate}>New Policy</button>
          )}
        </div>
      </div>

      {error && <div className="alert alert-error">{error}</div>}

      <div className="card">
        {loading ? (
          <div>Loading policies...</div>
        ) : policies.length === 0 ? (
          <div className="empty-state">No policies configured.</div>
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Name &amp; Description</th>
                  <th>Rule Type</th>
                  <th>Tool Scope</th>
                  <th>Priority</th>
                  <th>Version</th>
                  <th>Configuration</th>
                  <th>Status</th>
                  {isAdmin && <th>Actions</th>}
                </tr>
              </thead>
              <tbody>
                {policies.map((p) => (
                  <tr key={p.id}>
                    <td style={{ maxWidth: 260 }}>
                      <div className="mono" style={{ fontWeight: 600 }}>{p.name}</div>
                      <div style={{ fontSize: 12, color: 'var(--text-muted)' }}>{p.description}</div>
                    </td>
                    <td><span className="badge badge-info">{p.ruleType}</span></td>
                    <td className="mono">{p.applicableToolName || 'ALL TOOLS'}</td>
                    <td className="mono">{p.priority}</td>
                    <td className="mono">v{p.version}</td>
                    <td className="mono" style={{ maxWidth: 240, wordBreak: 'break-word' }}>{p.configJson}</td>
                    <td><StatusBadge value={p.enabled ? 'ENABLED' : 'DISABLED'} /></td>
                    {isAdmin && (
                      <td>
                        <div style={{ display: 'flex', gap: 6 }}>
                          <button className="btn btn-sm" onClick={() => openEdit(p)}>Edit</button>
                          <button
                            className={`btn btn-sm ${p.enabled ? 'btn-danger' : 'btn-success'}`}
                            onClick={() => toggleStatus(p)}
                          >
                            {p.enabled ? 'Disable' : 'Enable'}
                          </button>
                        </div>
                      </td>
                    )}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {(editPolicy || showCreate) && (
        <div className="modal-backdrop" onClick={() => { setEditPolicy(null); setShowCreate(false); }}>
          <div className="modal-panel" onClick={(e) => e.stopPropagation()}>
            <div className="modal-header">
              <h2 style={{ margin: 0, fontSize: 16 }}>
                {editPolicy ? `Edit Policy: ${editPolicy.name} (v${editPolicy.version})` : 'Create Policy Rule'}
              </h2>
              <button className="btn btn-sm" onClick={() => { setEditPolicy(null); setShowCreate(false); }}>Close</button>
            </div>
            <form onSubmit={editPolicy ? handleSaveEdit : handleCreate}>
              {showCreate && (
                <div className="two-col-grid">
                  <div className="form-group">
                    <label className="form-label">Policy Name</label>
                    <input className="input" value={name} onChange={(e) => setName(e.target.value)} required placeholder="e.g. ticket-approval-required" />
                  </div>
                  <div className="form-group">
                    <label className="form-label">Rule Type</label>
                    <select
                      className="select"
                      value={ruleType}
                      onChange={(e) => {
                        const rt = e.target.value as PolicyRuleType;
                        setRuleType(rt);
                        setConfigJson(DEFAULT_CONFIG_BY_TYPE[rt]);
                      }}
                    >
                      <option value="APPROVAL_REQUIRED">APPROVAL_REQUIRED</option>
                      <option value="MAX_AMOUNT">MAX_AMOUNT</option>
                      <option value="ROLE_ALLOWED">ROLE_ALLOWED</option>
                      <option value="RISK_THRESHOLD">RISK_THRESHOLD</option>
                      <option value="TOOL_ENABLED">TOOL_ENABLED</option>
                      <option value="TOOL_PROHIBITED">TOOL_PROHIBITED</option>
                    </select>
                  </div>
                </div>
              )}

              <div className="form-group">
                <label className="form-label">Description</label>
                <textarea className="textarea" rows={2} value={description} onChange={(e) => setDescription(e.target.value)} required />
              </div>

              <div className="two-col-grid">
                <div className="form-group">
                  <label className="form-label">Applicable Tool (blank = all tools)</label>
                  <input className="input" value={applicableToolName} onChange={(e) => setApplicableToolName(e.target.value)} placeholder="e.g. request_refund" />
                </div>
                <div className="form-group">
                  <label className="form-label">Priority (lower evaluates earlier)</label>
                  <input className="input" type="number" min={1} max={10000} value={priority} onChange={(e) => setPriority(Number(e.target.value))} required />
                </div>
              </div>

              <div className="two-col-grid">
                <div className="form-group">
                  <label className="form-label">Applicable Role (optional)</label>
                  <select className="select" value={applicableRole} onChange={(e) => setApplicableRole(e.target.value as Role | '')}>
                    <option value="">Any Role</option>
                    <option value="ADMIN">ADMIN</option>
                    <option value="OPERATOR">OPERATOR</option>
                    <option value="APPROVER">APPROVER</option>
                    <option value="VIEWER">VIEWER</option>
                  </select>
                </div>
                <div className="form-group">
                  <label className="form-label">Applicable Risk Level (optional)</label>
                  <select className="select" value={riskLevel} onChange={(e) => setRiskLevel(e.target.value as RiskLevel | '')}>
                    <option value="">Any Risk Level</option>
                    <option value="LOW">LOW</option>
                    <option value="MEDIUM">MEDIUM</option>
                    <option value="HIGH">HIGH</option>
                    <option value="CRITICAL">CRITICAL</option>
                  </select>
                </div>
              </div>

              <div className="form-group">
                <label className="form-label">Configuration JSON</label>
                <textarea className="textarea mono" rows={4} value={configJson} onChange={(e) => setConfigJson(e.target.value)} required />
              </div>

              <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
                <button type="button" className="btn" onClick={() => { setEditPolicy(null); setShowCreate(false); }}>Cancel</button>
                <button type="submit" className="btn btn-primary" disabled={saving}>
                  {saving ? 'Saving...' : editPolicy ? 'Save & Increment Version' : 'Create Policy'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
};
