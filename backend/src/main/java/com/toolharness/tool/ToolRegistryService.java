package com.toolharness.tool;

import com.toolharness.audit.AuditEventType;
import com.toolharness.audit.AuditService;
import com.toolharness.exception.ToolHarnessException;
import com.toolharness.security.AuthenticatedUser;
import com.toolharness.tool.dto.CreateToolRequest;
import com.toolharness.tool.dto.ToolDefinitionResponse;
import com.toolharness.tool.dto.UpdateToolRequest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ToolRegistryService {

    private final ToolDefinitionRepository toolRepository;
    private final ToolExecutorRegistry executorRegistry;
    private final JsonSchemaValidationService schemaValidationService;
    private final AuditService auditService;

    public ToolRegistryService(
            ToolDefinitionRepository toolRepository,
            ToolExecutorRegistry executorRegistry,
            JsonSchemaValidationService schemaValidationService,
            AuditService auditService
    ) {
        this.toolRepository = toolRepository;
        this.executorRegistry = executorRegistry;
        this.schemaValidationService = schemaValidationService;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<ToolDefinitionResponse> listTools(UUID tenantId) {
        return toolRepository.findByTenantIdOrderByNameAsc(tenantId).stream()
                .map(t -> ToolDefinitionResponse.from(t, executorRegistry.hasExecutor(t.getExecutorKey())))
                .toList();
    }

    @Transactional(readOnly = true)
    public ToolDefinitionResponse getTool(UUID tenantId, UUID toolId) {
        ToolDefinition tool = findOwnedTool(tenantId, toolId);
        return ToolDefinitionResponse.from(tool, executorRegistry.hasExecutor(tool.getExecutorKey()));
    }

    @Transactional(readOnly = true)
    public List<ToolDefinition> findEnabledToolsForTenant(UUID tenantId) {
        return toolRepository.findByTenantIdAndEnabledTrueOrderByNameAsc(tenantId);
    }

    @Transactional
    public ToolDefinitionResponse createTool(AuthenticatedUser actor, CreateToolRequest request) {
        if (toolRepository.findByTenantIdAndName(actor.tenantId(), request.name()).isPresent()) {
            throw new ToolHarnessException(HttpStatus.CONFLICT, "TOOL_ALREADY_EXISTS",
                    "A tool named '" + request.name() + "' already exists for this tenant");
        }
        if (!schemaValidationService.isValidSchemaDefinition(request.inputSchema())) {
            throw new ToolHarnessException(HttpStatus.BAD_REQUEST, "INVALID_SCHEMA",
                    "inputSchema must be a valid JSON Schema object");
        }
        String executorKey = normalizeAndValidateExecutorKey(request.executorKey());

        ToolDefinition tool = new ToolDefinition();
        tool.setTenantId(actor.tenantId());
        tool.setName(request.name().trim());
        tool.setDisplayName(request.displayName().trim());
        tool.setDescription(request.description().trim());
        tool.setCategory(request.category());
        tool.setOperationType(request.operationType());
        tool.setRiskLevel(request.riskLevel());
        tool.setInputSchema(request.inputSchema().trim());
        tool.setRequiresApproval(request.requiresApproval());
        tool.setEnabled(request.enabled());
        tool.setExecutorKey(executorKey);
        tool.setConstraintsJson(request.constraintsJson());

        ToolDefinition saved = toolRepository.save(tool);
        auditService.record(
                actor.tenantId(), actor.userId(), actor.email(),
                AuditEventType.TOOL_UPDATED,
                null, null, saved.getId(), saved.getName(), null,
                "Registered tool metadata '" + saved.getName() + "'",
                Map.of("category", saved.getCategory().name(), "riskLevel", saved.getRiskLevel().name())
        );

        return ToolDefinitionResponse.from(saved, executorRegistry.hasExecutor(saved.getExecutorKey()));
    }

    @Transactional
    public ToolDefinitionResponse updateTool(AuthenticatedUser actor, UUID toolId, UpdateToolRequest request) {
        ToolDefinition tool = findOwnedTool(actor.tenantId(), toolId);
        if (!schemaValidationService.isValidSchemaDefinition(request.inputSchema())) {
            throw new ToolHarnessException(HttpStatus.BAD_REQUEST, "INVALID_SCHEMA",
                    "inputSchema must be a valid JSON Schema object");
        }

        tool.setDisplayName(request.displayName().trim());
        tool.setDescription(request.description().trim());
        tool.setRiskLevel(request.riskLevel());
        tool.setInputSchema(request.inputSchema().trim());
        tool.setRequiresApproval(request.requiresApproval());
        tool.setConstraintsJson(request.constraintsJson());

        ToolDefinition saved = toolRepository.save(tool);
        auditService.record(
                actor.tenantId(), actor.userId(), actor.email(),
                AuditEventType.TOOL_UPDATED,
                null, null, saved.getId(), saved.getName(), null,
                "Updated tool definition '" + saved.getName() + "'",
                Map.of("riskLevel", saved.getRiskLevel().name(), "requiresApproval", saved.isRequiresApproval())
        );
        return ToolDefinitionResponse.from(saved, executorRegistry.hasExecutor(saved.getExecutorKey()));
    }

    @Transactional
    public ToolDefinitionResponse updateToolStatus(AuthenticatedUser actor, UUID toolId, boolean enabled) {
        ToolDefinition tool = findOwnedTool(actor.tenantId(), toolId);
        tool.setEnabled(enabled);
        ToolDefinition saved = toolRepository.save(tool);

        auditService.record(
                actor.tenantId(), actor.userId(), actor.email(),
                AuditEventType.TOOL_STATUS_CHANGED,
                null, null, saved.getId(), saved.getName(), null,
                "Tool '" + saved.getName() + "' " + (enabled ? "enabled" : "disabled"),
                Map.of("enabled", enabled)
        );
        return ToolDefinitionResponse.from(saved, executorRegistry.hasExecutor(saved.getExecutorKey()));
    }

    private ToolDefinition findOwnedTool(UUID tenantId, UUID toolId) {
        return toolRepository.findByIdAndTenantId(toolId, tenantId)
                .orElseThrow(() -> new ToolHarnessException(HttpStatus.NOT_FOUND, "TOOL_NOT_FOUND", "Tool not found"));
    }

    private String normalizeAndValidateExecutorKey(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            return null;
        }
        String trimmed = rawKey.trim();
        if (!executorRegistry.hasExecutor(trimmed)) {
            throw new ToolHarnessException(
                    HttpStatus.BAD_REQUEST,
                    "UNSUPPORTED_EXECUTOR",
                    "Unknown trusted executor key '" + trimmed + "'. Only compiled backend executors are permitted."
            );
        }
        return trimmed;
    }
}
