package com.toolharness.tool.executors;

import com.toolharness.domain.DemonstrationOrder;
import com.toolharness.domain.DemonstrationOrderRepository;
import com.toolharness.domain.RefundRequest;
import com.toolharness.domain.RefundRequestRepository;
import com.toolharness.exception.ToolHarnessException;
import com.toolharness.tool.ToolExecutionContext;
import com.toolharness.tool.ToolExecutor;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class RequestRefundExecutor implements ToolExecutor {

    private final DemonstrationOrderRepository orderRepository;
    private final RefundRequestRepository refundRequestRepository;

    public RequestRefundExecutor(
            DemonstrationOrderRepository orderRepository,
            RefundRequestRepository refundRequestRepository
    ) {
        this.orderRepository = orderRepository;
        this.refundRequestRepository = refundRequestRepository;
    }

    @Override
    public String executorKey() {
        return "request_refund";
    }

    @Override
    public Map<String, Object> execute(ToolExecutionContext context) {
        RefundRequest existing = refundRequestRepository
                .findByTenantIdAndExecutionId(context.tenantId(), context.executionId())
                .orElse(null);
        if (existing != null) {
            return toResultMap(existing);
        }

        String orderNumber = context.validatedArguments().path("orderId").asText().trim();
        BigDecimal amount = context.validatedArguments().path("amount").decimalValue().setScale(2, RoundingMode.HALF_UP);
        String reason = context.validatedArguments().path("reason").asText().trim();

        DemonstrationOrder order = orderRepository
                .findByTenantIdAndOrderNumberIgnoreCase(context.tenantId(), orderNumber)
                .orElseThrow(() -> new ToolHarnessException(
                        HttpStatus.NOT_FOUND,
                        "ORDER_NOT_FOUND",
                        "Order " + orderNumber + " was not found for the current tenant"
                ));

        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ToolHarnessException(HttpStatus.BAD_REQUEST, "INVALID_REFUND_AMOUNT", "Refund amount must be positive");
        }
        if (amount.compareTo(order.getTotalAmount()) > 0) {
            throw new ToolHarnessException(
                    HttpStatus.BAD_REQUEST,
                    "REFUND_EXCEEDS_ORDER_TOTAL",
                    "Requested refund amount exceeds order total of " + order.getTotalAmount() + " " + order.getCurrency()
            );
        }

        RefundRequest refund = new RefundRequest();
        refund.setTenantId(context.tenantId());
        refund.setExecutionId(context.executionId());
        refund.setOrderId(order.getId());
        refund.setOrderNumber(order.getOrderNumber());
        refund.setRequestedByUserId(context.requestingUserId());
        refund.setApprovedByUserId(context.approverUserId());
        refund.setAmount(amount);
        refund.setCurrency(order.getCurrency());
        refund.setReason(reason);
        refund.setSimulated(true);
        refund.setStatus("SIMULATED_REFUND_CREATED");

        RefundRequest saved = refundRequestRepository.save(refund);
        return toResultMap(saved);
    }

    private Map<String, Object> toResultMap(RefundRequest refund) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("refundRequestId", refund.getId().toString());
        result.put("orderId", refund.getOrderNumber());
        result.put("amount", refund.getAmount());
        result.put("currency", refund.getCurrency());
        result.put("reason", refund.getReason());
        result.put("simulated", refund.isSimulated());
        result.put("status", refund.getStatus());
        result.put("notice", "Simulated demonstration refund record created; no external payment gateway was contacted.");
        result.put("createdAt", refund.getCreatedAt().toString());
        return result;
    }
}
