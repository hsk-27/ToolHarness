-- ToolHarness Initial Relational Schema
-- All business tables are tenant-scoped with explicit foreign keys, unique constraints, and indexes.

CREATE TABLE tenants (
    id          UUID PRIMARY KEY,
    slug        VARCHAR(64)  NOT NULL UNIQUE,
    name        VARCHAR(128) NOT NULL,
    active      BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMP WITH TIME ZONE  NOT NULL,
    updated_at  TIMESTAMP WITH TIME ZONE  NOT NULL
);

CREATE TABLE users (
    id            UUID PRIMARY KEY,
    tenant_id     UUID         NOT NULL REFERENCES tenants(id),
    username      VARCHAR(64)  NOT NULL,
    email         VARCHAR(160) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    full_name     VARCHAR(128) NOT NULL,
    role          VARCHAR(32)  NOT NULL,
    can_approve   BOOLEAN      NOT NULL DEFAULT FALSE,
    active        BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at    TIMESTAMP WITH TIME ZONE  NOT NULL,
    updated_at    TIMESTAMP WITH TIME ZONE  NOT NULL,
    CONSTRAINT uq_users_tenant_username UNIQUE (tenant_id, username),
    CONSTRAINT chk_users_role CHECK (role IN ('ADMIN', 'OPERATOR', 'APPROVER', 'VIEWER'))
);

CREATE INDEX idx_users_tenant_id ON users(tenant_id);

CREATE TABLE tool_definitions (
    id                UUID PRIMARY KEY,
    tenant_id         UUID         NOT NULL REFERENCES tenants(id),
    name              VARCHAR(100) NOT NULL,
    display_name      VARCHAR(128) NOT NULL,
    description       TEXT         NOT NULL,
    category          VARCHAR(32)  NOT NULL,
    operation_type    VARCHAR(32)  NOT NULL,
    risk_level        VARCHAR(32)  NOT NULL,
    input_schema      TEXT         NOT NULL,
    requires_approval BOOLEAN      NOT NULL DEFAULT FALSE,
    enabled           BOOLEAN      NOT NULL DEFAULT TRUE,
    executor_key      VARCHAR(100),
    constraints_json  TEXT,
    created_at        TIMESTAMP WITH TIME ZONE  NOT NULL,
    updated_at        TIMESTAMP WITH TIME ZONE  NOT NULL,
    CONSTRAINT uq_tools_tenant_name UNIQUE (tenant_id, name),
    CONSTRAINT chk_tools_category CHECK (category IN ('READ', 'WRITE', 'FINANCIAL', 'ADMINISTRATIVE')),
    CONSTRAINT chk_tools_operation CHECK (operation_type IN ('READ', 'WRITE')),
    CONSTRAINT chk_tools_risk CHECK (risk_level IN ('LOW', 'MEDIUM', 'HIGH', 'CRITICAL'))
);

CREATE INDEX idx_tools_tenant_id ON tool_definitions(tenant_id);

CREATE TABLE policies (
    id                   UUID PRIMARY KEY,
    tenant_id            UUID         NOT NULL REFERENCES tenants(id),
    name                 VARCHAR(128) NOT NULL,
    description          TEXT         NOT NULL,
    enabled              BOOLEAN      NOT NULL DEFAULT TRUE,
    priority             INTEGER      NOT NULL DEFAULT 100,
    rule_type            VARCHAR(64)  NOT NULL,
    applicable_tool_name VARCHAR(100),
    applicable_role      VARCHAR(32),
    risk_level           VARCHAR(32),
    config_json          TEXT         NOT NULL,
    version              INTEGER      NOT NULL DEFAULT 1,
    created_at           TIMESTAMP WITH TIME ZONE  NOT NULL,
    updated_at           TIMESTAMP WITH TIME ZONE  NOT NULL,
    CONSTRAINT uq_policies_tenant_name UNIQUE (tenant_id, name),
    CONSTRAINT chk_policies_rule_type CHECK (
        rule_type IN ('ROLE_ALLOWED', 'RISK_THRESHOLD', 'APPROVAL_REQUIRED', 'MAX_AMOUNT', 'TOOL_ENABLED', 'TOOL_PROHIBITED')
    )
);

CREATE INDEX idx_policies_tenant_priority ON policies(tenant_id, priority);

CREATE TABLE conversations (
    id         UUID PRIMARY KEY,
    tenant_id  UUID         NOT NULL REFERENCES tenants(id),
    user_id    UUID         NOT NULL REFERENCES users(id),
    title      VARCHAR(200) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE  NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE  NOT NULL
);

CREATE INDEX idx_conversations_tenant_user ON conversations(tenant_id, user_id, updated_at DESC);

CREATE TABLE messages (
    id              UUID PRIMARY KEY,
    conversation_id UUID        NOT NULL REFERENCES conversations(id) ON DELETE CASCADE,
    tenant_id       UUID        NOT NULL REFERENCES tenants(id),
    sender_role     VARCHAR(32) NOT NULL,
    content         TEXT        NOT NULL,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT chk_messages_role CHECK (sender_role IN ('USER', 'ASSISTANT', 'SYSTEM'))
);

CREATE INDEX idx_messages_conversation ON messages(conversation_id, created_at);

CREATE TABLE tool_executions (
    id                       UUID PRIMARY KEY,
    tenant_id                UUID         NOT NULL REFERENCES tenants(id),
    conversation_id          UUID REFERENCES conversations(id),
    message_id               UUID REFERENCES messages(id),
    requesting_user_id       UUID         NOT NULL REFERENCES users(id),
    tool_id                  UUID REFERENCES tool_definitions(id),
    tool_name                VARCHAR(100) NOT NULL,
    idempotency_key          VARCHAR(128),
    proposed_arguments_json  TEXT         NOT NULL,
    validated_arguments_json TEXT,
    validation_passed        BOOLEAN      NOT NULL DEFAULT FALSE,
    validation_error         TEXT,
    policy_decision          VARCHAR(32),
    policy_decision_reason   TEXT,
    policy_version           INTEGER,
    status                   VARCHAR(32)  NOT NULL,
    result_json              TEXT,
    error_code               VARCHAR(64),
    error_message            TEXT,
    created_at               TIMESTAMP WITH TIME ZONE  NOT NULL,
    updated_at               TIMESTAMP WITH TIME ZONE  NOT NULL,
    completed_at             TIMESTAMP WITH TIME ZONE,
    CONSTRAINT uq_executions_tenant_idempotency UNIQUE (tenant_id, idempotency_key),
    CONSTRAINT chk_executions_status CHECK (
        status IN ('CREATED', 'VALIDATING', 'DENIED', 'PENDING_APPROVAL', 'APPROVED', 'EXECUTING', 'SUCCEEDED', 'FAILED', 'REJECTED')
    )
);

CREATE INDEX idx_executions_tenant_created ON tool_executions(tenant_id, created_at DESC);
CREATE INDEX idx_executions_tenant_status ON tool_executions(tenant_id, status);

CREATE TABLE policy_decisions (
    id                UUID PRIMARY KEY,
    tenant_id         UUID         NOT NULL REFERENCES tenants(id),
    execution_id      UUID         NOT NULL REFERENCES tool_executions(id),
    actor_user_id     UUID         NOT NULL REFERENCES users(id),
    tool_id           UUID REFERENCES tool_definitions(id),
    tool_name         VARCHAR(100) NOT NULL,
    decision          VARCHAR(32)  NOT NULL,
    reason            TEXT         NOT NULL,
    matched_policy_id UUID REFERENCES policies(id),
    policy_version    INTEGER      NOT NULL,
    evaluated_at      TIMESTAMP WITH TIME ZONE  NOT NULL,
    CONSTRAINT chk_policy_decisions_decision CHECK (decision IN ('ALLOW', 'DENY', 'REQUIRE_APPROVAL'))
);

CREATE INDEX idx_policy_decisions_tenant_eval ON policy_decisions(tenant_id, evaluated_at DESC);

CREATE TABLE approval_requests (
    id                      UUID PRIMARY KEY,
    tenant_id               UUID         NOT NULL REFERENCES tenants(id),
    execution_id            UUID         NOT NULL UNIQUE REFERENCES tool_executions(id),
    requesting_user_id      UUID         NOT NULL REFERENCES users(id),
    tool_id                 UUID         NOT NULL REFERENCES tool_definitions(id),
    tool_name               VARCHAR(100) NOT NULL,
    action_description      TEXT         NOT NULL,
    risk_level              VARCHAR(32)  NOT NULL,
    proposed_arguments_json TEXT         NOT NULL,
    snapshot_payload        TEXT         NOT NULL,
    snapshot_hash           VARCHAR(64)  NOT NULL,
    policy_decision         VARCHAR(32)  NOT NULL,
    policy_version          INTEGER      NOT NULL,
    status                  VARCHAR(32)  NOT NULL,
    reviewer_user_id        UUID REFERENCES users(id),
    review_comment          TEXT,
    reviewed_at             TIMESTAMP WITH TIME ZONE,
    expires_at              TIMESTAMP WITH TIME ZONE,
    created_at              TIMESTAMP WITH TIME ZONE  NOT NULL,
    updated_at              TIMESTAMP WITH TIME ZONE  NOT NULL,
    CONSTRAINT chk_approvals_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'EXPIRED'))
);

CREATE INDEX idx_approvals_tenant_status ON approval_requests(tenant_id, status, created_at DESC);

CREATE TABLE audit_events (
    id             UUID PRIMARY KEY,
    tenant_id      UUID REFERENCES tenants(id),
    actor_user_id  UUID REFERENCES users(id),
    actor_username VARCHAR(160),
    event_type     VARCHAR(64) NOT NULL,
    execution_id   UUID REFERENCES tool_executions(id),
    approval_id    UUID REFERENCES approval_requests(id),
    tool_id        UUID REFERENCES tool_definitions(id),
    tool_name      VARCHAR(100),
    decision       VARCHAR(32),
    description    TEXT        NOT NULL,
    metadata_json  TEXT,
    created_at     TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_audit_tenant_created ON audit_events(tenant_id, created_at DESC);
CREATE INDEX idx_audit_execution_id ON audit_events(execution_id);

CREATE TABLE demo_orders (
    id             UUID PRIMARY KEY,
    tenant_id      UUID           NOT NULL REFERENCES tenants(id),
    order_number   VARCHAR(64)    NOT NULL,
    customer_name  VARCHAR(128)   NOT NULL,
    customer_email VARCHAR(160)   NOT NULL,
    status         VARCHAR(32)    NOT NULL,
    total_amount   NUMERIC(12, 2) NOT NULL,
    currency       VARCHAR(8)     NOT NULL,
    items_summary  TEXT           NOT NULL,
    created_at     TIMESTAMP WITH TIME ZONE    NOT NULL,
    CONSTRAINT uq_demo_orders_tenant_num UNIQUE (tenant_id, order_number)
);

CREATE INDEX idx_demo_orders_tenant ON demo_orders(tenant_id);

CREATE TABLE support_tickets (
    id                 UUID PRIMARY KEY,
    tenant_id          UUID         NOT NULL REFERENCES tenants(id),
    execution_id       UUID         NOT NULL UNIQUE REFERENCES tool_executions(id),
    created_by_user_id UUID         NOT NULL REFERENCES users(id),
    title              VARCHAR(200) NOT NULL,
    description        TEXT         NOT NULL,
    priority           VARCHAR(16)  NOT NULL,
    status             VARCHAR(32)  NOT NULL,
    created_at         TIMESTAMP WITH TIME ZONE  NOT NULL
);

CREATE INDEX idx_support_tickets_tenant ON support_tickets(tenant_id, created_at DESC);

CREATE TABLE refund_requests (
    id                   UUID PRIMARY KEY,
    tenant_id            UUID           NOT NULL REFERENCES tenants(id),
    execution_id         UUID           NOT NULL UNIQUE REFERENCES tool_executions(id),
    order_id             UUID           NOT NULL REFERENCES demo_orders(id),
    order_number         VARCHAR(64)    NOT NULL,
    requested_by_user_id UUID           NOT NULL REFERENCES users(id),
    approved_by_user_id  UUID REFERENCES users(id),
    amount               NUMERIC(12, 2) NOT NULL,
    currency             VARCHAR(8)     NOT NULL,
    reason               TEXT           NOT NULL,
    simulated            BOOLEAN        NOT NULL DEFAULT TRUE,
    status               VARCHAR(32)    NOT NULL,
    created_at           TIMESTAMP WITH TIME ZONE    NOT NULL
);

CREATE INDEX idx_refund_requests_tenant ON refund_requests(tenant_id, created_at DESC);
