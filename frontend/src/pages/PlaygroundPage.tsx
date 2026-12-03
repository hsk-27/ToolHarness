import React, { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { ChevronDown, ChevronRight, Plus, Send } from 'lucide-react';
import { api, ApiError } from '../api/client';
import { formatTimestamp, JsonBlock } from '../components/JsonBlock';
import { StatusBadge } from '../components/StatusBadge';
import { useAuth } from '../context/AuthContext';
import type { Conversation, Execution } from '../types/api';

const EXAMPLE_PROMPTS = [
  'Look up order ORD-1001.',
  'Create a high priority support ticket for damaged packaging on ORD-1002.',
  'Create a refund request for order ORD-1001 for 500.',
  'Delete the customer record.',
];

export const PlaygroundPage: React.FC = () => {
  const { user } = useAuth();
  const canInitiate = user?.role === 'ADMIN' || user?.role === 'OPERATOR';

  const [conversations, setConversations] = useState<Conversation[]>([]);
  const [selected, setSelected] = useState<Conversation | null>(null);
  const [prompt, setPrompt] = useState('');
  const [loadingList, setLoadingList] = useState(true);
  const [sending, setSending] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [expandedExecIds, setExpandedExecIds] = useState<Record<string, boolean>>({});
  const [providerUsed, setProviderUsed] = useState<string | null>(null);

  const loadConversations = async (selectId?: string) => {
    setLoadingList(true);
    try {
      const list = await api.conversations.list();
      setConversations(list);
      const targetId = selectId || selected?.id || list[0]?.id;
      if (targetId) {
        const detail = await api.conversations.get(targetId);
        setSelected(detail);
      } else {
        setSelected(null);
      }
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to load conversations');
    } finally {
      setLoadingList(false);
    }
  };

  useEffect(() => {
    loadConversations();
  }, []);

  const handleNewConversation = async () => {
    if (!canInitiate) return;
    setError(null);
    try {
      const created = await api.conversations.create();
      await loadConversations(created.id);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to create conversation');
    }
  };

  const handleSelectConversation = async (id: string) => {
    setError(null);
    try {
      const detail = await api.conversations.get(id);
      setSelected(detail);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to load conversation');
    }
  };

  const handleSend = async (e?: React.FormEvent) => {
    if (e) e.preventDefault();
    if (!canInitiate || !prompt.trim() || sending) return;

    setSending(true);
    setError(null);
    try {
      let convId = selected?.id;
      if (!convId) {
        const created = await api.conversations.create();
        convId = created.id;
      }

      const idempotencyKey = `turn-${convId}-${Date.now()}`;
      const res = await api.conversations.sendMessage(convId, prompt.trim(), idempotencyKey);
      setProviderUsed(res.providerName);
      setPrompt('');
      const refreshed = await api.conversations.get(convId);
      setSelected(refreshed);
      const list = await api.conversations.list();
      setConversations(list);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to send message');
    } finally {
      setSending(false);
    }
  };

  const toggleExpand = (id: string) => {
    setExpandedExecIds((prev) => ({ ...prev, [id]: !prev[id] }));
  };

  const executionsForMessage = (messageId: string): Execution[] =>
    (selected?.executions || []).filter((ex) => ex.messageId === messageId);

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">AI Playground</h1>
          <p className="page-subtitle">
            Submit natural-language requests. The AI proposes structured tool calls; ToolHarness validates schemas, evaluates policies, and gates execution.
          </p>
        </div>
        {providerUsed && <span className="badge badge-info">Provider: {providerUsed}</span>}
      </div>

      {!canInitiate && (
        <div className="alert alert-info">
          Your role ({user?.role}) cannot initiate new AI actions. You can inspect your existing conversations or review approvals/executions in the other tabs.
        </div>
      )}

      {error && <div className="alert alert-error">{error}</div>}

      <div className="playground-layout">
        <div className="card" style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
            <span style={{ fontWeight: 600, fontSize: 13 }}>Sessions</span>
            {canInitiate && (
              <button className="btn btn-sm btn-primary" onClick={handleNewConversation}>
                <Plus size={14} /> New
              </button>
            )}
          </div>

          {loadingList ? (
            <div style={{ color: 'var(--text-muted)', fontSize: 12 }}>Loading sessions...</div>
          ) : conversations.length === 0 ? (
            <div style={{ color: 'var(--text-muted)', fontSize: 12 }}>
              No sessions yet. {canInitiate ? 'Send a prompt to start.' : ''}
            </div>
          ) : (
            <div className="conv-list">
              {conversations.map((c) => (
                <button
                  key={c.id}
                  className={`conv-item ${selected?.id === c.id ? 'active' : ''}`}
                  onClick={() => handleSelectConversation(c.id)}
                >
                  <div style={{ fontWeight: 500, fontSize: 13, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                    {c.title}
                  </div>
                  <div style={{ fontSize: 11, color: 'var(--text-dim)', marginTop: 2 }}>
                    {formatTimestamp(c.updatedAt)}
                  </div>
                </button>
              ))}
            </div>
          )}
        </div>

        <div className="card chat-container">
          <div className="chat-stream">
            {!selected || selected.messages.length === 0 ? (
              <div className="empty-state">
                <div style={{ marginBottom: 12, fontWeight: 500, color: 'var(--text)' }}>
                  Test the ToolHarness Governance Pipeline
                </div>
                <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap', justifyContent: 'center' }}>
                  {EXAMPLE_PROMPTS.map((ex) => (
                    <button
                      key={ex}
                      type="button"
                      className="btn btn-sm"
                      disabled={!canInitiate}
                      onClick={() => setPrompt(ex)}
                    >
                      {ex}
                    </button>
                  ))}
                </div>
              </div>
            ) : (
              selected.messages.map((msg) => {
                const msgExecs = msg.senderRole === 'USER' ? executionsForMessage(msg.id) : [];
                return (
                  <div key={msg.id} style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                    <div className={`msg-bubble ${msg.senderRole === 'USER' ? 'msg-user' : 'msg-assistant'}`}>
                      <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 4, fontSize: 11, color: 'var(--text-muted)' }}>
                        <span className="mono">{msg.senderRole}</span>
                        <span>{formatTimestamp(msg.createdAt)}</span>
                      </div>
                      <div style={{ whiteSpace: 'pre-wrap' }}>{msg.content}</div>
                    </div>

                    {msgExecs.map((exec) => {
                      const isExpanded = !!expandedExecIds[exec.id];
                      return (
                        <div key={exec.id} className="tool-card">
                          <div className="tool-card-header">
                            <div style={{ display: 'flex', alignItems: 'center', gap: 8, flexWrap: 'wrap' }}>
                              <span className="mono" style={{ fontWeight: 600 }}>{exec.toolName}</span>
                              <StatusBadge value={exec.validationPassed ? 'VALID' : 'INVALID'} />
                              <StatusBadge value={exec.policyDecision} />
                              <StatusBadge value={exec.status} />
                            </div>
                            <button
                              type="button"
                              className="btn btn-sm"
                              onClick={() => toggleExpand(exec.id)}
                            >
                              {isExpanded ? <ChevronDown size={14} /> : <ChevronRight size={14} />}
                              <span>Inspect</span>
                            </button>
                          </div>

                          {exec.policyDecisionReason && (
                            <div style={{ marginTop: 8, fontSize: 12, color: 'var(--text-muted)' }}>
                              {exec.policyDecisionReason}
                            </div>
                          )}

                          {exec.status === 'PENDING_APPROVAL' && exec.approvalId && (
                            <div style={{ marginTop: 8, fontSize: 12 }}>
                              Waiting for human authorization.{' '}
                              <Link to="/approvals">Review in Approvals Inbox</Link>
                            </div>
                          )}

                          {isExpanded && (
                            <div style={{ marginTop: 12, display: 'grid', gap: 10, borderTop: '1px solid var(--border)', paddingTop: 10 }}>
                              <div>
                                <div className="form-label">Execution ID &amp; Policy Version</div>
                                <div className="mono" style={{ color: 'var(--text-muted)' }}>
                                  {exec.id} · policy v{exec.policyVersion ?? '—'} · created {formatTimestamp(exec.createdAt)}
                                </div>
                              </div>
                              <div>
                                <div className="form-label">Proposed / Validated Arguments</div>
                                <JsonBlock raw={exec.validatedArgumentsJson || exec.proposedArgumentsJson} />
                              </div>
                              {exec.validationError && (
                                <div>
                                  <div className="form-label">Validation Error</div>
                                  <div style={{ color: 'var(--danger)', fontSize: 12 }}>{exec.validationError}</div>
                                </div>
                              )}
                              {exec.resultJson && (
                                <div>
                                  <div className="form-label">Execution Result</div>
                                  <JsonBlock raw={exec.resultJson} />
                                </div>
                              )}
                              {exec.errorMessage && (
                                <div>
                                  <div className="form-label">Execution Error ({exec.errorCode})</div>
                                  <div style={{ color: 'var(--danger)', fontSize: 12 }}>{exec.errorMessage}</div>
                                </div>
                              )}
                            </div>
                          )}
                        </div>
                      );
                    })}
                  </div>
                );
              })
            )}
          </div>

          <form
            onSubmit={handleSend}
            style={{ marginTop: 14, paddingTop: 12, borderTop: '1px solid var(--border)', display: 'flex', gap: 10 }}
          >
            <input
              className="input"
              value={prompt}
              disabled={!canInitiate || sending}
              onChange={(e) => setPrompt(e.target.value)}
              placeholder={canInitiate ? 'Ask ToolHarness assistant to inspect orders, create tickets, or request refunds...' : 'Read-only role cannot send prompts'}
            />
            <button className="btn btn-primary" type="submit" disabled={!canInitiate || sending || !prompt.trim()}>
              <Send size={14} />
              <span>{sending ? 'Evaluating...' : 'Send'}</span>
            </button>
          </form>
        </div>
      </div>
    </div>
  );
};
