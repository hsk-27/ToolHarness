package com.toolharness.domain;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DemonstrationOrderRepository extends JpaRepository<DemonstrationOrder, UUID> {
    Optional<DemonstrationOrder> findByTenantIdAndOrderNumberIgnoreCase(UUID tenantId, String orderNumber);
}
