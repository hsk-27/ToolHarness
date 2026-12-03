package com.toolharness.approval.dto;

import jakarta.validation.constraints.Size;

public record ApprovalDecisionRequest(
        @Size(max = 1000, message = "Review comment must not exceed 1000 characters")
        String comment
) {
}
