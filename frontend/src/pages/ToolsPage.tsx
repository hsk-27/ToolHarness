import React, { useEffect, useState } from 'react';
import { api, ApiError } from '../api/client';
import { JsonBlock } from '../components/JsonBlock';
import { StatusBadge } from '../components/StatusBadge';
import { useAuth } from '../context/AuthContext';
import type { RiskLevel, ToolDefinition } from '../types/api';

export const ToolsPage: React.FC = () => {
  const { user } = useAuth();
  const isAdmin = user?.role === 'ADMIN';

  const [tools, setTools] = useState<ToolDefinition[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [inspectTool, setInspectTool] = useState<ToolDefinition | null>(null);
  const [editTool, setEditTool] = useState<ToolDefinition | null>(null);
  const [displayName, setDisplayName] = useState('');
  const [description, setDescription] = useState('');
  const [riskLevel, setRiskLevel] = useState<RiskLevel>('LOW');
  const [requiresApproval, setRequiresApproval] = useState(false);
  const [inputSchema, setInputSchema] = useState('');
  const [saving, setSaving] = useState(false);

  const loadTools = async () => {
    setLoading(true);
    setError(null);
    try {
      const list = await api.tools.list();
      setTools(list);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to load tools');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadTools();
  }, []);

  const toggleStatus = async (tool: ToolDefinition) => {
    if (!isAdmin) return;
    setError(null);
    try {
      const updated = await api.tools.setStatus(tool.id, !tool.enabled);
      setTools((prev) => prev.map((t) => (t.id === updated.id ? updated : t)));
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to update tool status');
    }
  };

  const openEdit = (tool: ToolDefinition) => {
    setEditTool(tool);
    setDisplayName(tool.displayName);
    setDescription(tool.description);
    setRiskLevel(tool.riskLevel);
    setRequiresApproval(tool.requiresApproval);
    setInputSchema(tool.inputSchema);
  };

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!editTool) return;
    try {
      JSON.parse(inputSchema);
    } catch {
      setError('Input Schema must be valid JSON.');
      return;
    }
    setSaving(true);
    setError(null);
    try {
      const updated = await api.tools.update(editTool.id, {
        displayName: displayName.trim(),
        description: description.trim(),
        riskLevel,
        inputSchema,
        requiresApproval,
        constraintsJson: editTool.constraintsJson,
      });
      setTools((prev) => prev.map((t) => (t.id === updated.id ? updated : t)));
      setEditTool(null);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to save tool metadata');
    } finally {
      setSaving(false);
    }
  };

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">Registered Tool Registry</h1>
          <p className="page-subtitle">
            Only tools bound to compiled, trusted backend executors can run. AI models never define or execute arbitrary code.
          </p>
        </div>
        <button className="btn btn-sm" onClick={loadTools}>Refresh</button>
      </div>

      {error && <div className="alert alert-error">{error}</div>}

      <div className="card">
        {loading ? (
          <div>Loading tool registry...</div>
        ) : tools.length === 0 ? (
          <div className="empty-state">No tools registered for this tenant.</div>
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Name</th>
                  <th>Category</th>
                  <th>Op</th>
                  <th>Risk</th>
                  <th>Approval Req</th>
                  <th>Executor</th>
                  <th>Status</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {tools.map((t) => (
                  <tr key={t.id}>
                    <td>
                      <div className="mono" style={{ fontWeight: 600 }}>{t.name}</div>
                      <div style={{ fontSize: 12, color: 'var(--text-muted)' }}>{t.displayName}</div>
                    </td>
                    <td><StatusBadge value={t.category} /></td>
                    <td className="mono">{t.operationType}</td>
                    <td><StatusBadge value={t.riskLevel} /></td>
                    <td>{t.requiresApproval ? 'Yes' : 'No'}</td>
                    <td>
                      {t.executable ? (
                        <span className="badge badge-info">Trusted: {t.executorKey}</span>
                      ) : (
                        <span className="badge badge-neutral">Non-Executable</span>
                      )}
                    </td>
                    <td><StatusBadge value={t.enabled ? 'ENABLED' : 'DISABLED'} /></td>
                    <td>
                      <div style={{ display: 'flex', gap: 6 }}>
                        <button className="btn btn-sm" onClick={() => setInspectTool(t)}>Schema</button>
                        {isAdmin && (
                          <>
                            <button className="btn btn-sm" onClick={() => openEdit(t)}>Edit</button>
                            <button
                              className={`btn btn-sm ${t.enabled ? 'btn-danger' : 'btn-success'}`}
                              onClick={() => toggleStatus(t)}
                            >
                              {t.enabled ? 'Disable' : 'Enable'}
                            </button>
                          </>
                        )}
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {inspectTool && (
        <div className="modal-backdrop" onClick={() => setInspectTool(null)}>
          <div className="modal-panel" onClick={(e) => e.stopPropagation()}>
            <div className="modal-header">
              <div>
                <h2 style={{ margin: 0, fontSize: 16 }}>{inspectTool.displayName}</h2>
                <div className="mono" style={{ color: 'var(--text-muted)' }}>{inspectTool.name}</div>
              </div>
              <button className="btn btn-sm" onClick={() => setInspectTool(null)}>Close</button>
            </div>
            <p style={{ marginTop: 0, color: 'var(--text-muted)' }}>{inspectTool.description}</p>
            <div className="form-label">JSON Schema Input Contract</div>
            <JsonBlock raw={inspectTool.inputSchema} />
          </div>
        </div>
      )}

      {editTool && (
        <div className="modal-backdrop" onClick={() => setEditTool(null)}>
          <div className="modal-panel" onClick={(e) => e.stopPropagation()}>
            <div className="modal-header">
              <h2 style={{ margin: 0, fontSize: 16 }}>Edit Tool Metadata: {editTool.name}</h2>
              <button className="btn btn-sm" onClick={() => setEditTool(null)}>Close</button>
            </div>
            <form onSubmit={handleSave}>
              <div className="form-group">
                <label className="form-label">Display Name</label>
                <input className="input" value={displayName} onChange={(e) => setDisplayName(e.target.value)} required />
              </div>
              <div className="form-group">
                <label className="form-label">Description</label>
                <textarea className="textarea" rows={2} value={description} onChange={(e) => setDescription(e.target.value)} required />
              </div>
              <div className="two-col-grid">
                <div className="form-group">
                  <label className="form-label">Risk Level</label>
                  <select className="select" value={riskLevel} onChange={(e) => setRiskLevel(e.target.value as RiskLevel)}>
                    <option value="LOW">LOW</option>
                    <option value="MEDIUM">MEDIUM</option>
                    <option value="HIGH">HIGH</option>
                    <option value="CRITICAL">CRITICAL</option>
                  </select>
                </div>
                <div className="form-group" style={{ display: 'flex', alignItems: 'center', gap: 8, paddingTop: 22 }}>
                  <input
                    id="tool-req-approval"
                    type="checkbox"
                    checked={requiresApproval}
                    onChange={(e) => setRequiresApproval(e.target.checked)}
                  />
                  <label htmlFor="tool-req-approval">Requires Human Approval</label>
                </div>
              </div>
              <div className="form-group">
                <label className="form-label">Input JSON Schema</label>
                <textarea className="textarea mono" rows={8} value={inputSchema} onChange={(e) => setInputSchema(e.target.value)} required />
              </div>
              <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
                <button type="button" className="btn" onClick={() => setEditTool(null)}>Cancel</button>
                <button type="submit" className="btn btn-primary" disabled={saving}>
                  {saving ? 'Saving...' : 'Save Changes'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
};
