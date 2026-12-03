# ToolHarness — AI Action & Policy Control Plane

ToolHarness is a modular-monolith AI Action and Policy Control Plane built with **Java 21**, **Spring Boot 3**, **PostgreSQL**, and **React + TypeScript**. It places a deterministic backend governance layer between an AI language model and trusted backend tool executors.

A language model can **propose** structured tool calls, but it can never execute them directly, choose arbitrary endpoints, or grant itself permissions. Every proposal passes through schema validation, deterministic policy evaluation, role-based authorization, tenant isolation, human approval workflows (when required), and append-only audit logging.

---

## Core Capabilities

- **AI Tool-Call Proposals**: Bounded orchestration loop (max 3 tool rounds per turn) via `AIProvider` abstraction (`DeterministicMockAIProvider` for key-free local/test execution and `OpenAICompatibleAIProvider` for real Chat Completions APIs).
- **Persistent Tool Registry**: Tenant-scoped tool definitions with categories (`READ`, `WRITE`, `FINANCIAL`, `ADMINISTRATIVE`), risk classifications (`LOW`, `MEDIUM`, `HIGH`, `CRITICAL`), and trusted Spring bean executors (`ToolExecutorRegistry`).
- **JSON Schema Argument Validation**: Strict validation using `com.networknt:json-schema-validator` rejecting missing fields, wrong types, unexpected properties, invalid enums, out-of-range numbers, malformed JSON, and null violations.
- **Deterministic Policy Engine**: Evaluates `ALLOW`, `DENY`, or `REQUIRE_APPROVAL` independently of the AI model using a strict conservative precedence order and persisted `PolicyDecision` records.
- **Immutable Human Approval Workflow**:
  - Generates a canonical action snapshot and SHA-256 hash (`SnapshotHasher`).
  - Blocks requester self-approval by default.
  - Uses pessimistic database locking (`PESSIMISTIC_WRITE`) to prevent concurrent double approvals or duplicate execution.
  - Verifies snapshot integrity and detects stale policy versions before executing.
- **Controlled Execution & Idempotency**: Explicit `ExecutionStatus` state machine with valid transition checks, tenant-scoped `idempotency_key` deduplication, and unique execution constraints on created domain records.
- **Multi-Tenancy & RBAC**: Stateless JWT authentication with BCrypt password hashing and backend enforcement for `ADMIN`, `OPERATOR`, `APPROVER`, and `VIEWER` roles. All queries are tenant-scoped from the authenticated security context.
- **Audit Logging**: Append-only application audit trail (`AuditEvent`) with automatic secret redaction.
- **Operator Console**: React + TypeScript dashboard for Overview metrics, AI Playground, Approvals Inbox, Execution History, Tool Registry, Policy Management, and Audit Logs.

---

## Architecture

```text
User
  │
  ▼
React + TypeScript Console (/api/*)
  │
  ▼
Spring Boot Modular Monolith
  ├── Security & Auth (JWT + BCrypt + Tenant Context + RBAC)
  ├── Conversation Orchestrator (Bounded max-3-round loop)
  │     └── AIProvider (Deterministic Mock OR OpenAI-Compatible Adapter)
  │           └── Returns Untrusted ProposedToolCall(toolName, rawArgs)
  ├── ToolRegistry & JsonSchemaValidationService
  ├── PolicyEvaluationService ──► ALLOW / DENY / REQUIRE_APPROVAL
  ├── ApprovalService (Immutable Snapshot + SHA-256 + Pessimistic Lock)
  ├── ExecutionService ──► Trusted ToolExecutor Beans Only
  └── AuditService ──► PostgreSQL (Flyway Migrations)
```

**Trusted Executors vs. Model Proposals**: The language model receives only enabled tool names, descriptions, and JSON schemas for the authenticated tenant. It has zero access to database credentials, environment variables, API keys, or executable code. Registered tools without a compiled `ToolExecutor` bean (such as `delete_customer`) cannot execute under any circumstance.

---

## Policy Evaluation Precedence

`PolicyEvaluationService` evaluates rules conservatively in strict order (denials always override approvals and allows):

1. **Tenant & Active User Validation**: Actor must be active and match tool tenant.
2. **Explicit Prohibition Rules (`TOOL_PROHIBITED`)**: Immediate `DENY`.
3. **Tool Availability & Trusted Executor Check**: Disabled tools or tools without a compiled `ToolExecutor` bean receive `DENY`.
4. **Validated Input Check**: Arguments must have passed JSON Schema validation.
5. **Other Explicit Deny Rules**: `TOOL_ENABLED=false`, `RISK_THRESHOLD` `denyAtOrAboveRisk`, and `CRITICAL` risk operations receive `DENY`.
6. **Role Permissions**: `VIEWER` is denied; `ROLE_ALLOWED` rules are checked; `APPROVER` cannot initiate tool executions unless explicitly permitted.
7. **Tool Constraints**: `MAX_AMOUNT` limits and domain checks (e.g., `request_refund` verifies the order exists in the tenant and requested amount does not exceed order total).
8. **Approval Requirements**: `APPROVAL_REQUIRED`, `MAX_AMOUNT` `requireApprovalAbove`, `RISK_THRESHOLD` `maxAutoApproveRisk`, or `tool.requiresApproval` return `REQUIRE_APPROVAL`.
9. **Final Decision**: Returns `ALLOW`.

---

## Technology Stack

- **Backend**: Java 21, Spring Boot 3.4, Spring Web, Spring Security, Spring Data JPA, Hibernate, Jakarta Bean Validation, Flyway, PostgreSQL, JJWT 0.12, NetworkNT JSON Schema Validator, Springdoc OpenAPI, JUnit 5, Mockito.
- **Frontend**: React 18, TypeScript, Vite, React Router, Lucide Icons.
- **Infrastructure**: Docker, Docker Compose, PostgreSQL 16, Nginx, GitHub Actions CI.

---

## Project Structure

```text
ToolHarness/
├── backend/
│   ├── pom.xml
│   ├── Dockerfile
│   └── src/
│       ├── main/java/com/toolharness/
│       │   ├── ai/            # AIProvider interface, OpenAICompatibleAIProvider, DeterministicMockAIProvider
│       │   ├── approval/      # ApprovalRequest, SnapshotHasher, ApprovalService, ApprovalController
│       │   ├── audit/         # AuditEvent, AuditService (redaction), AuditController
│       │   ├── auth/          # Login, /me endpoint, AuthService
│       │   ├── common/        # HealthController
│       │   ├── config/        # SecurityConfig, OpenApiConfig, ToolHarnessProperties, DevDataSeeder
│       │   ├── conversation/  # Conversation/Message persistence & bounded orchestration
│       │   ├── dashboard/     # Summary & recent-activity aggregates
│       │   ├── domain/        # DemonstrationOrder, SupportTicket, RefundRequest
│       │   ├── exception/     # GlobalExceptionHandler (@RestControllerAdvice)
│       │   ├── execution/     # ExecutionStatus lifecycle, ExecutionService, ExecutionController
│       │   ├── policy/        # Policy rules, PolicyEvaluationService, PolicyManagementService
│       │   ├── security/      # JwtService, JwtAuthenticationFilter, AuthenticatedUser
│       │   ├── tenant/        # Tenant entity & repository
│       │   ├── tool/          # ToolRegistry, JsonSchemaValidationService, trusted executors
│       │   └── user/          # User entity & Role enum
│       ├── main/resources/
│       │   ├── application.yml
│       │   ├── application-dev.yml
│       │   └── db/migration/V1__init_schema.sql
│       └── test/java/com/toolharness/
├── frontend/
│   ├── package.json
│   ├── Dockerfile
│   ├── nginx.conf
│   └── src/
│       ├── api/client.ts
│       ├── components/
│       ├── context/AuthContext.tsx
│       ├── pages/             # Overview, Playground, Approvals, Executions, Tools, Policies, AuditLogs, Login
│       └── types/api.ts
├── .github/workflows/ci.yml
├── .env.example
├── docker-compose.yml
└── README.md
```

---

## Setup & Local Execution

### Option 1: Docker Compose (Recommended)

1. Copy `.env.example` to `.env` if you want custom values (or use defaults for local `dev` mode).
2. Start PostgreSQL, Backend, and Frontend:
   ```bash
   docker compose up --build
   ```
3. Access:
   - Frontend Dashboard: `http://localhost:3000`
   - Backend API: `http://localhost:8080/api/health`
   - Swagger UI / OpenAPI: `http://localhost:8080/swagger-ui.html`

### Option 2: Separate Local Development

**Prerequisites**: Java 21, Maven 3.9+, Node.js 20+, PostgreSQL 16 (or Docker for Postgres only).

1. Start PostgreSQL:
   ```bash
   docker compose up -d postgres
   ```
2. Run the backend (with `dev` profile for seeded accounts/orders):
   ```bash
   cd backend
   mvn spring-boot:run -Dspring-boot.run.profiles=dev
   ```
3. Run the frontend:
   ```bash
   cd frontend
   npm install
   npm run dev
   ```
4. Open `http://localhost:5173`.

### Enabling a Real LLM Provider

By default `AI_PROVIDER_MODE=mock` uses `DeterministicMockAIProvider` so all workflows work without an external key. To connect an OpenAI-compatible provider:

```bash
export AI_PROVIDER_MODE=openai
export AI_PROVIDER_API_KEY=your_api_key_here
export AI_PROVIDER_BASE_URL=https://api.openai.com/v1
export AI_PROVIDER_MODEL=gpt-4o-mini
```

---

## Development Credentials (`dev` Profile Only)

`DevDataSeeder` runs **only** when `SPRING_PROFILES_ACTIVE=dev` and `toolharness.seed.enabled=true`. Never enable `dev` seeding in production.

**Primary Tenant (`acme-corp`)**:

| Role | Email | Password | Capabilities |
| :--- | :--- | :--- | :--- |
| `ADMIN` | `admin@acme.toolharness.local` | `Admin@1234` | Manage tools & policies, use playground, view audit/executions, approve others' requests |
| `OPERATOR` | `operator@acme.toolharness.local` | `Operator@1234` | Use AI playground, initiate executions, view execution & audit history |
| `APPROVER` | `approver@acme.toolharness.local` | `Approver@1234` | Review & approve/reject pending action snapshots |
| `VIEWER` | `viewer@acme.toolharness.local` | `Viewer@1234` | Read-only overview, execution history, and audit logs |

**Secondary Tenant (`globex-inc`, for cross-tenant isolation testing)**:
- `admin@globex.toolharness.local` / `Globex@1234` (`ADMIN`)

---

## Three Principal Demonstration Workflows

1. **ALLOW (Low-Risk Read)**:
   - Sign in as `operator@acme.toolharness.local` and ask: `"Look up order ORD-1001."`
   - AI proposes `lookup_order`, backend validates JSON schema, policy engine returns `ALLOW`, executor returns Alice Johnson's order from `demo_orders`.
2. **REQUIRE_APPROVAL (High-Risk Financial Simulation)**:
   - As `operator@acme.toolharness.local`, ask: `"Create a refund request for order ORD-1001 for 500."`
   - Policy engine returns `REQUIRE_APPROVAL`; execution enters `PENDING_APPROVAL`; an immutable snapshot + SHA-256 hash is created in `approval_requests`. No `refund_requests` row exists yet.
   - Sign in as `approver@acme.toolharness.local`, inspect the snapshot in **Approvals**, and confirm **Approve & Execute Snapshot**. The backend verifies the hash, policy version, and non-self-approval rule, then creates a single `SIMULATED_REFUND_CREATED` record.
3. **DENY (Prohibited Operation)**:
   - Ask: `"Delete the customer record."`
   - `delete_customer` is blocked by `TOOL_PROHIBITED`, `CRITICAL` risk, and lack of a trusted executor. The backend records `DENY` and `DENIED` with an audit event; nothing executes.

---

## Testing

- **Backend unit & integration tests**:
  ```bash
  cd backend
  mvn test
  ```
- **Frontend type-check & production build**:
  ```bash
  cd frontend
  npm install
  npm run build
  ```

---

## Known Security Limitations

- ToolHarness governs **only** tools explicitly registered with compiled backend `ToolExecutor` implementations in this application.
- Prompt instructions supplied to the AI model are **not** a security boundary; prompt injection detection is not claimed as a deterministic guarantee. All security relies on backend schema validation, RBAC, tenant scoping, and deterministic policy rules.
- Policy evaluation is deterministic only across the implemented rule types (`ROLE_ALLOWED`, `RISK_THRESHOLD`, `APPROVAL_REQUIRED`, `MAX_AMOUNT`, `TOOL_ENABLED`, `TOOL_PROHIBITED`).
- `request_refund` is a **simulated** demonstration operation persisted in `refund_requests`; it does not connect to any real payment processor or banking system.
- Audit logs are append-only through the application API, not cryptographically chained or tamper-evident at the storage layer.
