package com.toolharness.policy;

import java.util.UUID;

public record PolicyEvaluationResult(
        PolicyDecisionType decision,
        String reason,
        UUID matchedPolicyId,
        int policyVersion
) {
}
