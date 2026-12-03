package com.toolharness.conversation;

import com.toolharness.conversation.dto.ConversationResponse;
import com.toolharness.conversation.dto.CreateConversationRequest;
import com.toolharness.conversation.dto.SendMessageRequest;
import com.toolharness.conversation.dto.SendMessageResponse;
import com.toolharness.security.AuthenticatedUser;
import com.toolharness.security.SecurityUtils;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/conversations")
public class ConversationController {

    private final ConversationService conversationService;

    public ConversationController(ConversationService conversationService) {
        this.conversationService = conversationService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR', 'APPROVER', 'VIEWER')")
    public List<ConversationResponse> listConversations() {
        AuthenticatedUser user = SecurityUtils.requireCurrentUser();
        return conversationService.listConversations(user);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ConversationResponse createConversation(
            @Valid @RequestBody(required = false) CreateConversationRequest request
    ) {
        AuthenticatedUser user = SecurityUtils.requireCurrentUser();
        return conversationService.createConversation(user, request != null ? request.title() : null);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR', 'APPROVER', 'VIEWER')")
    public ConversationResponse getConversation(@PathVariable UUID id) {
        AuthenticatedUser user = SecurityUtils.requireCurrentUser();
        return conversationService.getConversation(user, id);
    }

    @PostMapping("/{id}/messages")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public SendMessageResponse sendMessage(
            @PathVariable UUID id,
            @Valid @RequestBody SendMessageRequest request,
            @RequestHeader(value = "X-Idempotency-Key", required = false) String idempotencyKey
    ) {
        AuthenticatedUser user = SecurityUtils.requireCurrentUser();
        return conversationService.sendMessage(user, id, request.content(), idempotencyKey);
    }
}
