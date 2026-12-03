package com.toolharness.approval;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface ApprovalRequestRepository extends JpaRepository<ApprovalRequest, UUID> {

    Optional<ApprovalRequest> findByIdAndTenantId(UUID id, UUID tenantId);

    Optional<ApprovalRequest> findByTenantIdAndExecutionId(UUID tenantId, UUID executionId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM ApprovalRequest a WHERE a.id = :id AND a.tenantId = :tenantId")
    Optional<ApprovalRequest> findByIdAndTenantIdForUpdate(UUID id, UUID tenantId);

    Page<ApprovalRequest> findByTenantIdOrderByCreatedAtDesc(UUID tenantId, Pageable pageable);

    Page<ApprovalRequest> findByTenantIdAndStatusOrderByCreatedAtDesc(UUID tenantId, ApprovalStatus status, Pageable pageable);

    long countByTenantIdAndStatus(UUID tenantId, ApprovalStatus status);
}
