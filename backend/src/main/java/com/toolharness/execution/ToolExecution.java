package com.toolharness.execution;

import com.toolharness.policy.PolicyDecisionType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "tool_executions")
public class ToolExecution {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "conversation_id")
    private UUID conversationId;

    @Column(name = "message_id")
    private UUID messageId;

    @Column(name = "requesting_user_id", nullable = false)
    private UUID requestingUserId;

    @Column(name = "tool_id")
    private UUID toolId;

    @Column(name = "tool_name", nullable = false, length = 100)
    private String toolName;

    @Column(name = "idempotency_key", length = 128)
    private String idempotencyKey;

    @Column(name = "proposed_arguments_json", nullable = false, columnDefinition = "TEXT")
    private String proposedArgumentsJson;

    @Column(name = "validated_arguments_json", columnDefinition = "TEXT")
    private String validatedArgumentsJson;

    @Column(name = "validation_passed", nullable = false)
    private boolean validationPassed = false;

    @Column(name = "validation_error", columnDefinition = "TEXT")
    private String validationError;

    @Enumerated(EnumType.STRING)
    @Column(name = "policy_decision", length = 32)
    private PolicyDecisionType policyDecision;

    @Column(name = "policy_decision_reason", columnDefinition = "TEXT")
    private String policyDecisionReason;

    @Column(name = "policy_version")
    private Integer policyVersion;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private ExecutionStatus status = ExecutionStatus.CREATED;

    @Column(name = "result_json", columnDefinition = "TEXT")
    private String resultJson;

    @Column(name = "error_code", length = 64)
    private String errorCode;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    public ToolExecution() {}

    @PrePersist
    void onCreate() {
        if (this.id == null) {
            this.id = UUID.randomUUID();
        }
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public void transitionTo(ExecutionStatus next) {
        if (!this.status.canTransitionTo(next)) {
            throw new IllegalStateException("Invalid execution state transition: " + this.status + " -> " + next);
        }
        this.status = next;
        if (next == ExecutionStatus.SUCCEEDED || next == ExecutionStatus.FAILED
                || next == ExecutionStatus.DENIED || next == ExecutionStatus.REJECTED) {
            this.completedAt = Instant.now();
        }
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getTenantId() { return tenantId; }
    public void setTenantId(UUID tenantId) { this.tenantId = tenantId; }
    public UUID getConversationId() { return conversationId; }
    public void setConversationId(UUID conversationId) { this.conversationId = conversationId; }
    public UUID getMessageId() { return messageId; }
    public void setMessageId(UUID messageId) { this.messageId = messageId; }
    public UUID getRequestingUserId() { return requestingUserId; }
    public void setRequestingUserId(UUID requestingUserId) { this.requestingUserId = requestingUserId; }
    public UUID getToolId() { return toolId; }
    public void setToolId(UUID toolId) { this.toolId = toolId; }
    public String getToolName() { return toolName; }
    public void setToolName(String toolName) { this.toolName = toolName; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }
    public String getProposedArgumentsJson() { return proposedArgumentsJson; }
    public void setProposedArgumentsJson(String proposedArgumentsJson) { this.proposedArgumentsJson = proposedArgumentsJson; }
    public String getValidatedArgumentsJson() { return validatedArgumentsJson; }
    public void setValidatedArgumentsJson(String validatedArgumentsJson) { this.validatedArgumentsJson = validatedArgumentsJson; }
    public boolean isValidationPassed() { return validationPassed; }
    public void setValidationPassed(boolean validationPassed) { this.validationPassed = validationPassed; }
    public String getValidationError() { return validationError; }
    public void setValidationError(String validationError) { this.validationError = validationError; }
    public PolicyDecisionType getPolicyDecision() { return policyDecision; }
    public void setPolicyDecision(PolicyDecisionType policyDecision) { this.policyDecision = policyDecision; }
    public String getPolicyDecisionReason() { return policyDecisionReason; }
    public void setPolicyDecisionReason(String policyDecisionReason) { this.policyDecisionReason = policyDecisionReason; }
    public Integer getPolicyVersion() { return policyVersion; }
    public void setPolicyVersion(Integer policyVersion) { this.policyVersion = policyVersion; }
    public ExecutionStatus getStatus() { return status; }
    public void setStatus(ExecutionStatus status) { this.status = status; }
    public String getResultJson() { return resultJson; }
    public void setResultJson(String resultJson) { this.resultJson = resultJson; }
    public String getErrorCode() { return errorCode; }
    public void setErrorCode(String errorCode) { this.errorCode = errorCode; }
    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Instant getCompletedAt() { return completedAt; }
}
