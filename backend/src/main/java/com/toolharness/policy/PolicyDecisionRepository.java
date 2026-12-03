package com.toolharness.policy;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PolicyDecisionRepository extends JpaRepository<PolicyDecision, UUID> {
    List<PolicyDecision> findByTenantIdAndExecutionIdOrderByEvaluatedAtDesc(UUID tenantId, UUID executionId);
}
