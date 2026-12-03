package com.toolharness.tool.executors;

import com.toolharness.domain.SupportTicket;
import com.toolharness.domain.SupportTicketRepository;
import com.toolharness.tool.ToolExecutionContext;
import com.toolharness.tool.ToolExecutor;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class CreateSupportTicketExecutor implements ToolExecutor {

    private final SupportTicketRepository ticketRepository;

    public CreateSupportTicketExecutor(SupportTicketRepository ticketRepository) {
        this.ticketRepository = ticketRepository;
    }

    @Override
    public String executorKey() {
        return "create_support_ticket";
    }

    @Override
    public Map<String, Object> execute(ToolExecutionContext context) {
        SupportTicket existing = ticketRepository
                .findByTenantIdAndExecutionId(context.tenantId(), context.executionId())
                .orElse(null);
        if (existing != null) {
            return toResultMap(existing);
        }

        String title = context.validatedArguments().path("title").asText().trim();
        String description = context.validatedArguments().path("description").asText().trim();
        String priority = context.validatedArguments().path("priority").asText("MEDIUM").trim().toUpperCase(Locale.ROOT);

        SupportTicket ticket = new SupportTicket();
        ticket.setTenantId(context.tenantId());
        ticket.setExecutionId(context.executionId());
        ticket.setCreatedByUserId(context.requestingUserId());
        ticket.setTitle(title);
        ticket.setDescription(description);
        ticket.setPriority(priority);
        ticket.setStatus("OPEN");

        SupportTicket saved = ticketRepository.save(ticket);
        return toResultMap(saved);
    }

    private Map<String, Object> toResultMap(SupportTicket ticket) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("ticketId", ticket.getId().toString());
        result.put("title", ticket.getTitle());
        result.put("priority", ticket.getPriority());
        result.put("status", ticket.getStatus());
        result.put("createdAt", ticket.getCreatedAt().toString());
        return result;
    }
}
