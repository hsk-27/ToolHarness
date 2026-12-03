package com.toolharness.tool;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ToolDefinitionRepository extends JpaRepository<ToolDefinition, UUID> {

    List<ToolDefinition> findByTenantIdOrderByNameAsc(UUID tenantId);

    List<ToolDefinition> findByTenantIdAndEnabledTrueOrderByNameAsc(UUID tenantId);

    Optional<ToolDefinition> findByIdAndTenantId(UUID id, UUID tenantId);

    Optional<ToolDefinition> findByTenantIdAndName(UUID tenantId, String name);
}
