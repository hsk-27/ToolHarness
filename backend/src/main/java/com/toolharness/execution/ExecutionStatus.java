package com.toolharness.execution;

import java.util.Map;
import java.util.Set;

public enum ExecutionStatus {
    CREATED,
    VALIDATING,
    DENIED,
    PENDING_APPROVAL,
    APPROVED,
    EXECUTING,
    SUCCEEDED,
    FAILED,
    REJECTED;

    private static final Map<ExecutionStatus, Set<ExecutionStatus>> ALLOWED_TRANSITIONS = Map.of(
            CREATED, Set.of(VALIDATING, DENIED, FAILED),
            VALIDATING, Set.of(DENIED, PENDING_APPROVAL, EXECUTING, FAILED),
            PENDING_APPROVAL, Set.of(APPROVED, REJECTED, DENIED),
            APPROVED, Set.of(EXECUTING, FAILED),
            EXECUTING, Set.of(SUCCEEDED, FAILED),
            DENIED, Set.of(),
            SUCCEEDED, Set.of(),
            FAILED, Set.of(),
            REJECTED, Set.of()
    );

    public boolean canTransitionTo(ExecutionStatus next) {
        return ALLOWED_TRANSITIONS.getOrDefault(this, Set.of()).contains(next);
    }
}
