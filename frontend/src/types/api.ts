export type Role = 'ADMIN' | 'OPERATOR' | 'APPROVER' | 'VIEWER';
export type PolicyDecisionType = 'ALLOW' | 'DENY' | 'REQUIRE_APPROVAL';
export type ExecutionStatus =
  | 'CREATED'
  | 'VALIDATING'
  | 'DENIED'
  | 'PENDING_APPROVAL'
  | 'APPROVED'
  | 'EXECUTING'
  | 'SUCCEEDED'
  | 'FAILED'
  | 'REJECTED';
export type ApprovalStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'EXPIRED';
export type RiskLevel = 'LOW' | 'MEDIUM' | 'HIGH' | 'CRITICAL';
export type ToolCategory = 'READ' | 'WRITE' | 'FINANCIAL' | 'ADMINISTRATIVE';
export type OperationType = 'READ' | 'WRITE';
export type PolicyRuleType =
  | 'ROLE_ALLOWED'
  | 'RISK_THRESHOLD'
  | 'APPROVAL_REQUIRED'
  | 'MAX_AMOUNT'
  | 'TOOL_ENABLED'
  | 'TOOL_PROHIBITED';

export interface UserProfile {
  id: string;
  tenantId: string;
  tenantSlug: string;
  tenantName: string;
  username: string;
  email: string;
  fullName: string;
  role: Role;
  canApprove: boolean;
  hasApprovalAuthority: boolean;
}

export interface AuthResponse {
  accessToken: string;
  tokenType: string;
  expiresInMs: number;
  user: UserProfile;
}

export interface PageResponse<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
  number: number;
  size: number;
}

export interface ToolDefinition {
  id: string;
  tenantId: string;
  name: string;
  displayName: string;
  description: string;
  category: ToolCategory;
  operationType: OperationType;
  riskLevel: RiskLevel;
  inputSchema: string;
  requiresApproval: boolean;
  enabled: boolean;
  executable: boolean;
  executorKey: string | null;
  constraintsJson: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface Policy {
  id: string;
  tenantId: string;
  name: string;
  description: string;
  enabled: boolean;
  priority: number;
  ruleType: PolicyRuleType;
  applicableToolName: string | null;
  applicableRole: Role | null;
  riskLevel: RiskLevel | null;
  configJson: string;
  version: number;
  createdAt: string;
  updatedAt: string;
}

export interface Execution {
  id: string;
  tenantId: string;
  conversationId: string | null;
  messageId: string | null;
  requestingUserId: string;
  requestingUsername: string;
  toolId: string | null;
  toolName: string;
  idempotencyKey: string | null;
  proposedArgumentsJson: string;
  validatedArgumentsJson: string | null;
  validationPassed: boolean;
  validationError: string | null;
  policyDecision: PolicyDecisionType | null;
  policyDecisionReason: string | null;
  policyVersion: number | null;
  status: ExecutionStatus;
  resultJson: string | null;
  errorCode: string | null;
  errorMessage: string | null;
  approvalId: string | null;
  createdAt: string;
  updatedAt: string;
  completedAt: string | null;
}

export interface ApprovalRequest {
  id: string;
  tenantId: string;
  executionId: string;
  requestingUserId: string;
  requestingUsername: string;
  toolId: string;
  toolName: string;
  actionDescription: string;
  riskLevel: RiskLevel;
  proposedArgumentsJson: string;
  snapshotPayload: string;
  snapshotHash: string;
  policyDecision: PolicyDecisionType;
  policyVersion: number;
  status: ApprovalStatus;
  reviewerUserId: string | null;
  reviewerUsername: string | null;
  reviewComment: string | null;
  reviewedAt: string | null;
  expiresAt: string | null;
  executionStatus: ExecutionStatus | null;
  executionResultJson: string | null;
  executionErrorMessage: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface AuditEvent {
  id: string;
  tenantId: string | null;
  actorUserId: string | null;
  actorUsername: string | null;
  eventType: string;
  executionId: string | null;
  approvalId: string | null;
  toolId: string | null;
  toolName: string | null;
  decision: string | null;
  description: string;
  metadataJson: string | null;
  createdAt: string;
}

export interface ConversationMessage {
  id: string;
  senderRole: 'USER' | 'ASSISTANT' | 'SYSTEM';
  content: string;
  createdAt: string;
}

export interface Conversation {
  id: string;
  tenantId: string;
  userId: string;
  title: string;
  createdAt: string;
  updatedAt: string;
  messages: ConversationMessage[];
  executions: Execution[];
}

export interface SendMessageResponse {
  userMessage: ConversationMessage;
  assistantMessage: ConversationMessage;
  executions: Execution[];
  providerName: string;
}

export interface DashboardSummary {
  totalExecutions: number;
  succeededExecutions: number;
  deniedExecutions: number;
  pendingApprovals: number;
  failedExecutions: number;
  rejectedExecutions: number;
  enabledTools: number;
  totalTools: number;
  enabledPolicies: number;
  toolUsage: { toolName: string; executionCount: number }[];
}

export interface DashboardRecentActivity {
  recentExecutions: Execution[];
  recentAuditEvents: AuditEvent[];
}
