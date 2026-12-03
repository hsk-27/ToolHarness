package com.toolharness.execution;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface ToolExecutionRepository extends JpaRepository<ToolExecution, UUID>, JpaSpecificationExecutor<ToolExecution> {

    Optional<ToolExecution> findByIdAndTenantId(UUID id, UUID tenantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT e FROM ToolExecution e WHERE e.id = :id AND e.tenantId = :tenantId")
    Optional<ToolExecution> findByIdAndTenantIdForUpdate(UUID id, UUID tenantId);

    Optional<ToolExecution> findByTenantIdAndIdempotencyKey(UUID tenantId, String idempotencyKey);

    List<ToolExecution> findByTenantIdAndConversationIdOrderByCreatedAtAsc(UUID tenantId, UUID conversationId);

    Page<ToolExecution> findByTenantIdOrderByCreatedAtDesc(UUID tenantId, Pageable pageable);

    long countByTenantId(UUID tenantId);

    long countByTenantIdAndStatus(UUID tenantId, ExecutionStatus status);

    @Query("SELECT e.toolName, COUNT(e) FROM ToolExecution e WHERE e.tenantId = :tenantId GROUP BY e.toolName ORDER BY COUNT(e) DESC")
    List<Object[]> countUsageByTool(UUID tenantId);
}
