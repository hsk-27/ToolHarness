package com.toolharness.tool.executors;

import com.toolharness.domain.DemonstrationOrder;
import com.toolharness.domain.DemonstrationOrderRepository;
import com.toolharness.exception.ToolHarnessException;
import com.toolharness.tool.ToolExecutionContext;
import com.toolharness.tool.ToolExecutor;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class LookupOrderExecutor implements ToolExecutor {

    private final DemonstrationOrderRepository orderRepository;

    public LookupOrderExecutor(DemonstrationOrderRepository orderRepository) {
        this.orderRepository = orderRepository;
    }

    @Override
    public String executorKey() {
        return "lookup_order";
    }

    @Override
    public Map<String, Object> execute(ToolExecutionContext context) {
        String orderId = context.validatedArguments().path("orderId").asText().trim();
        DemonstrationOrder order = orderRepository
                .findByTenantIdAndOrderNumberIgnoreCase(context.tenantId(), orderId)
                .orElseThrow(() -> new ToolHarnessException(
                        HttpStatus.NOT_FOUND,
                        "ORDER_NOT_FOUND",
                        "Order " + orderId + " was not found for the current tenant"
                ));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("orderId", order.getOrderNumber());
        result.put("customerName", order.getCustomerName());
        result.put("customerEmail", order.getCustomerEmail());
        result.put("status", order.getStatus());
        result.put("totalAmount", order.getTotalAmount());
        result.put("currency", order.getCurrency());
        result.put("itemsSummary", order.getItemsSummary());
        result.put("createdAt", order.getCreatedAt().toString());
        return result;
    }
}
