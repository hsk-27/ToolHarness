package com.toolharness.tool;

import com.toolharness.security.AuthenticatedUser;
import com.toolharness.security.SecurityUtils;
import com.toolharness.tool.dto.CreateToolRequest;
import com.toolharness.tool.dto.ToolDefinitionResponse;
import com.toolharness.tool.dto.UpdateToolRequest;
import com.toolharness.tool.dto.UpdateToolStatusRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/tools")
public class ToolController {

    private final ToolRegistryService toolRegistryService;

    public ToolController(ToolRegistryService toolRegistryService) {
        this.toolRegistryService = toolRegistryService;
    }

    @GetMapping
    public List<ToolDefinitionResponse> listTools() {
        AuthenticatedUser user = SecurityUtils.requireCurrentUser();
        return toolRegistryService.listTools(user.tenantId());
    }

    @GetMapping("/{id}")
    public ToolDefinitionResponse getTool(@PathVariable UUID id) {
        AuthenticatedUser user = SecurityUtils.requireCurrentUser();
        return toolRegistryService.getTool(user.tenantId(), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    public ToolDefinitionResponse createTool(@Valid @RequestBody CreateToolRequest request) {
        AuthenticatedUser user = SecurityUtils.requireCurrentUser();
        return toolRegistryService.createTool(user, request);
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ToolDefinitionResponse updateTool(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateToolRequest request
    ) {
        AuthenticatedUser user = SecurityUtils.requireCurrentUser();
        return toolRegistryService.updateTool(user, id, request);
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    public ToolDefinitionResponse updateToolStatus(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateToolStatusRequest request
    ) {
        AuthenticatedUser user = SecurityUtils.requireCurrentUser();
        return toolRegistryService.updateToolStatus(user, id, request.enabled());
    }
}
