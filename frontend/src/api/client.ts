import type {
  ApprovalRequest,
  ApprovalStatus,
  AuditEvent,
  AuthResponse,
  Conversation,
  DashboardRecentActivity,
  DashboardSummary,
  Execution,
  ExecutionStatus,
  PageResponse,
  Policy,
  PolicyDecisionType,
  PolicyRuleType,
  RiskLevel,
  Role,
  SendMessageResponse,
  ToolCategory,
  ToolDefinition,
  OperationType,
  UserProfile,
} from '../types/api';

const API_BASE = import.meta.env.VITE_API_BASE_URL || '/api';
const TOKEN_STORAGE_KEY = 'toolharness_access_token';

export class ApiError extends Error {
  status: number;
  code: string;
  fieldErrors?: Record<string, string> | null;

  constructor(status: number, code: string, message: string, fieldErrors?: Record<string, string> | null) {
    super(message);
    this.status = status;
    this.code = code;
    this.fieldErrors = fieldErrors;
  }
}

let unauthorizedHandler: (() => void) | null = null;

export function setUnauthorizedHandler(handler: () => void) {
  unauthorizedHandler = handler;
}

export function getStoredToken(): string | null {
  return localStorage.getItem(TOKEN_STORAGE_KEY);
}

export function setStoredToken(token: string | null) {
  if (token) {
    localStorage.setItem(TOKEN_STORAGE_KEY, token);
  } else {
    localStorage.removeItem(TOKEN_STORAGE_KEY);
  }
}

async function request<T>(path: string, options: RequestInit = {}): Promise<T> {
  const token = getStoredToken();
  const headers = new Headers(options.headers || {});
  if (!headers.has('Content-Type') && options.body) {
    headers.set('Content-Type', 'application/json');
  }
  if (token) {
    headers.set('Authorization', `Bearer ${token}`);
  }

  const res = await fetch(`${API_BASE}${path}`, {
    ...options,
    headers,
  });

  if (res.status === 401) {
    if (!path.startsWith('/auth/login') && unauthorizedHandler) {
      unauthorizedHandler();
    }
  }

  const text = await res.text();
  const data = text ? JSON.parse(text) : null;

  if (!res.ok) {
    throw new ApiError(
      res.status,
      data?.code || 'HTTP_ERROR',
      data?.message || `Request failed with status ${res.status}`,
      data?.fieldErrors
    );
  }

  return data as T;
}

function buildQuery(params: Record<string, string | number | undefined | null>): string {
  const qs = new URLSearchParams();
  Object.entries(params).forEach(([k, v]) => {
    if (v !== undefined && v !== null && String(v).trim() !== '') {
      qs.set(k, String(v));
    }
  });
  const s = qs.toString();
  return s ? `?${s}` : '';
}

export const api = {
  auth: {
    login: (email: string, password: string, tenantSlug?: string) =>
      request<AuthResponse>('/auth/login', {
        method: 'POST',
        body: JSON.stringify({ email, password, tenantSlug: tenantSlug || null }),
      }),
    me: () => request<UserProfile>('/auth/me'),
  },

  dashboard: {
    summary: () => request<DashboardSummary>('/dashboard/summary'),
    recentActivity: () => request<DashboardRecentActivity>('/dashboard/recent-activity'),
  },

  conversations: {
    list: () => request<Conversation[]>('/conversations'),
    create: (title?: string) =>
      request<Conversation>('/conversations', {
        method: 'POST',
        body: JSON.stringify({ title: title || null }),
      }),
    get: (id: string) => request<Conversation>(`/conversations/${id}`),
    sendMessage: (id: string, content: string, idempotencyKey?: string) =>
      request<SendMessageResponse>(`/conversations/${id}/messages`, {
        method: 'POST',
        headers: idempotencyKey ? { 'X-Idempotency-Key': idempotencyKey } : undefined,
        body: JSON.stringify({ content }),
      }),
  },

  approvals: {
    list: (status?: ApprovalStatus | '', page = 0, size = 20) =>
      request<PageResponse<ApprovalRequest>>(`/approvals${buildQuery({ status, page, size })}`),
    get: (id: string) => request<ApprovalRequest>(`/approvals/${id}`),
    approve: (id: string, comment?: string) =>
      request<ApprovalRequest>(`/approvals/${id}/approve`, {
        method: 'POST',
        body: JSON.stringify({ comment: comment || null }),
      }),
    reject: (id: string, comment?: string) =>
      request<ApprovalRequest>(`/approvals/${id}/reject`, {
        method: 'POST',
        body: JSON.stringify({ comment: comment || null }),
      }),
  },

  executions: {
    list: (params: {
      status?: ExecutionStatus | '';
      decision?: PolicyDecisionType | '';
      toolName?: string;
      search?: string;
      page?: number;
      size?: number;
    }) => request<PageResponse<Execution>>(`/executions${buildQuery(params)}`),
    get: (id: string) => request<Execution>(`/executions/${id}`),
    events: (id: string) => request<AuditEvent[]>(`/executions/${id}/events`),
  },

  tools: {
    list: () => request<ToolDefinition[]>('/tools'),
    get: (id: string) => request<ToolDefinition>(`/tools/${id}`),
    create: (payload: {
      name: string;
      displayName: string;
      description: string;
      category: ToolCategory;
      operationType: OperationType;
      riskLevel: RiskLevel;
      inputSchema: string;
      requiresApproval: boolean;
      enabled: boolean;
      executorKey: string | null;
    }) =>
      request<ToolDefinition>('/tools', {
        method: 'POST',
        body: JSON.stringify(payload),
      }),
    update: (
      id: string,
      payload: {
        displayName: string;
        description: string;
        riskLevel: RiskLevel;
        inputSchema: string;
        requiresApproval: boolean;
        constraintsJson: string | null;
      }
    ) =>
      request<ToolDefinition>(`/tools/${id}`, {
        method: 'PATCH',
        body: JSON.stringify(payload),
      }),
    setStatus: (id: string, enabled: boolean) =>
      request<ToolDefinition>(`/tools/${id}/status`, {
        method: 'PATCH',
        body: JSON.stringify({ enabled }),
      }),
  },

  policies: {
    list: () => request<Policy[]>('/policies'),
    create: (payload: {
      name: string;
      description: string;
      enabled: boolean;
      priority: number;
      ruleType: PolicyRuleType;
      applicableToolName: string | null;
      applicableRole: Role | null;
      riskLevel: RiskLevel | null;
      configJson: string;
    }) =>
      request<Policy>('/policies', {
        method: 'POST',
        body: JSON.stringify(payload),
      }),
    update: (
      id: string,
      payload: {
        description: string;
        priority: number;
        applicableToolName: string | null;
        applicableRole: Role | null;
        riskLevel: RiskLevel | null;
        configJson: string;
      }
    ) =>
      request<Policy>(`/policies/${id}`, {
        method: 'PATCH',
        body: JSON.stringify(payload),
      }),
    setStatus: (id: string, enabled: boolean) =>
      request<Policy>(`/policies/${id}/status`, {
        method: 'PATCH',
        body: JSON.stringify({ enabled }),
      }),
  },

  audit: {
    list: (params: {
      actor?: string;
      eventType?: string;
      toolName?: string;
      executionId?: string;
      decision?: string;
      from?: string;
      to?: string;
      page?: number;
      size?: number;
    }) => request<PageResponse<AuditEvent>>(`/audit${buildQuery(params)}`),
  },
};
