package com.toolharness.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RefundRequestRepository extends JpaRepository<RefundRequest, UUID> {
    Optional<RefundRequest> findByTenantIdAndExecutionId(UUID tenantId, UUID executionId);

    List<RefundRequest> findByTenantIdAndOrderNumberIgnoreCase(UUID tenantId, String orderNumber);
}
