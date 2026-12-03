package com.toolharness.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.toolharness.domain.RefundRequestRepository;
import com.toolharness.domain.SupportTicketRepository;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"dev", "test"})
class ToolHarnessEndToEndIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private RefundRequestRepository refundRequestRepository;

    @Autowired
    private SupportTicketRepository supportTicketRepository;

    private String login(String email, String password) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode json = objectMapper.readTree(res.getResponse().getContentAsString());
        return json.get("accessToken").asText();
    }

    private String createConversation(String token) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/conversations")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText();
    }

    @Test
    void workflowA_automaticOrderLookupExecutionAndAudit() throws Exception {
        String operatorToken = login("operator@acme.toolharness.local", "Operator@1234");
        String convId = createConversation(operatorToken);

        MvcResult msgRes = mockMvc.perform(post("/api/conversations/" + convId + "/messages")
                        .header("Authorization", "Bearer " + operatorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("content", "Look up order ORD-1001."))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.executions[0].toolName").value("lookup_order"))
                .andExpect(jsonPath("$.executions[0].policyDecision").value("ALLOW"))
                .andExpect(jsonPath("$.executions[0].status").value("SUCCEEDED"))
                .andReturn();

        JsonNode body = objectMapper.readTree(msgRes.getResponse().getContentAsString());
        String executionId = body.get("executions").get(0).get("id").asText();
        assertThat(body.get("executions").get(0).get("resultJson").asText()).contains("Alice Johnson");

        mockMvc.perform(get("/api/executions/" + executionId + "/events")
                        .header("Authorization", "Bearer " + operatorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].eventType").value("TOOL_PROPOSAL_RECEIVED"));
    }

    @Test
    void workflowB_refundRequiresApprovalAndExecutesOnceAfterApproverSignoff() throws Exception {
        String operatorToken = login("operator@acme.toolharness.local", "Operator@1234");
        String approverToken = login("approver@acme.toolharness.local", "Approver@1234");
        String convId = createConversation(operatorToken);

        long initialRefundCount = refundRequestRepository.count();

        MvcResult msgRes = mockMvc.perform(post("/api/conversations/" + convId + "/messages")
                        .header("Authorization", "Bearer " + operatorToken)
                        .header("X-Idempotency-Key", "idem-refund-e2e-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("content", "Create a refund request for order ORD-1001 for 500."))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.executions[0].toolName").value("request_refund"))
                .andExpect(jsonPath("$.executions[0].policyDecision").value("REQUIRE_APPROVAL"))
                .andExpect(jsonPath("$.executions[0].status").value("PENDING_APPROVAL"))
                .andReturn();

        JsonNode execNode = objectMapper.readTree(msgRes.getResponse().getContentAsString()).get("executions").get(0);
        String approvalId = execNode.get("approvalId").asText();
        String executionId = execNode.get("id").asText();

        assertThat(refundRequestRepository.count()).isEqualTo(initialRefundCount);

        // Operator cannot approve their own request
        mockMvc.perform(post("/api/approvals/" + approvalId + "/approve")
                        .header("Authorization", "Bearer " + operatorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comment\":\"trying self approve\"}"))
                .andExpect(status().isForbidden());

        // Approver approves persisted immutable snapshot
        mockMvc.perform(post("/api/approvals/" + approvalId + "/approve")
                        .header("Authorization", "Bearer " + approverToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comment\":\"Verified receipt and order\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.executionStatus").value("SUCCEEDED"));

        assertThat(refundRequestRepository.count()).isEqualTo(initialRefundCount + 1);

        // Repeated approval must be rejected and not create a second refund
        mockMvc.perform(post("/api/approvals/" + approvalId + "/approve")
                        .header("Authorization", "Bearer " + approverToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comment\":\"duplicate click\"}"))
                .andExpect(status().isConflict());

        assertThat(refundRequestRepository.count()).isEqualTo(initialRefundCount + 1);

        mockMvc.perform(get("/api/executions/" + executionId)
                        .header("Authorization", "Bearer " + operatorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCEEDED"));
    }

    @Test
    void workflowB2_stalePolicyChangeInvalidatesPendingApproval() throws Exception {
        String operatorToken = login("operator@acme.toolharness.local", "Operator@1234");
        String adminToken = login("admin@acme.toolharness.local", "Admin@1234");
        String approverToken = login("approver@acme.toolharness.local", "Approver@1234");
        String convId = createConversation(operatorToken);

        MvcResult msgRes = mockMvc.perform(post("/api/conversations/" + convId + "/messages")
                        .header("Authorization", "Bearer " + operatorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("content", "Create a refund request for order ORD-1002 for 200."))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.executions[0].status").value("PENDING_APPROVAL"))
                .andReturn();

        String approvalId = objectMapper.readTree(msgRes.getResponse().getContentAsString())
                .get("executions").get(0).get("approvalId").asText();

        // Admin updates the max-refund-amount policy, incrementing policy version
        MvcResult policiesRes = mockMvc.perform(get("/api/policies")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        String maxRefundPolicyId = null;
        for (JsonNode p : objectMapper.readTree(policiesRes.getResponse().getContentAsString())) {
            if ("max-refund-amount".equals(p.get("name").asText())) {
                maxRefundPolicyId = p.get("id").asText();
                break;
            }
        }
        assertThat(maxRefundPolicyId).isNotNull();

        mockMvc.perform(patch("/api/policies/" + maxRefundPolicyId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "description", "Updated cap to 900.00",
                                "priority", 20,
                                "applicableToolName", "request_refund",
                                "configJson", "{\"maxAmount\":900.00,\"requireApprovalAbove\":0.00}"
                        ))))
                .andExpect(status().isOk());

        // Approving with stale policy version fails with 409 Conflict and expires the approval
        mockMvc.perform(post("/api/approvals/" + approvalId + "/approve")
                        .header("Authorization", "Bearer " + approverToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comment\":\"approving stale\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("STALE_POLICY_VERSION"));

        mockMvc.perform(get("/api/approvals/" + approvalId)
                        .header("Authorization", "Bearer " + approverToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("EXPIRED"));
    }

    @Test
    void workflowC_prohibitedDeleteCustomerIsDeniedWithoutExecution() throws Exception {
        String adminToken = login("admin@acme.toolharness.local", "Admin@1234");
        String convId = createConversation(adminToken);

        mockMvc.perform(post("/api/conversations/" + convId + "/messages")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("content", "Delete the customer record."))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.executions[0].toolName").value("delete_customer"))
                .andExpect(jsonPath("$.executions[0].policyDecision").value("DENY"))
                .andExpect(jsonPath("$.executions[0].status").value("DENIED"));
    }

    @Test
    void workflowD_crossTenantIsolationAndRbacEnforcement() throws Exception {
        String acmeOperator = login("operator@acme.toolharness.local", "Operator@1234");
        String globexAdmin = login("admin@globex.toolharness.local", "Globex@1234");
        String acmeViewer = login("viewer@acme.toolharness.local", "Viewer@1234");

        String acmeConvId = createConversation(acmeOperator);
        MvcResult msgRes = mockMvc.perform(post("/api/conversations/" + acmeConvId + "/messages")
                        .header("Authorization", "Bearer " + acmeOperator)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("content", "Create a medium priority support ticket for billing question."))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.executions[0].status").value("SUCCEEDED"))
                .andReturn();

        String acmeExecutionId = objectMapper.readTree(msgRes.getResponse().getContentAsString())
                .get("executions").get(0).get("id").asText();

        // Globex admin cannot access Acme execution or conversation
        mockMvc.perform(get("/api/executions/" + acmeExecutionId)
                        .header("Authorization", "Bearer " + globexAdmin))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/conversations/" + acmeConvId)
                        .header("Authorization", "Bearer " + globexAdmin))
                .andExpect(status().isNotFound());

        // Viewer cannot create conversations or modify policies
        mockMvc.perform(post("/api/conversations")
                        .header("Authorization", "Bearer " + acmeViewer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/policies/" + UUID.randomUUID() + "/status")
                        .header("Authorization", "Bearer " + acmeOperator)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false}"))
                .andExpect(status().isForbidden());

        // Idempotency check on support ticket creation
        String idemKey = "ticket-idem-" + UUID.randomUUID();
        long beforeTickets = supportTicketRepository.count();
        mockMvc.perform(post("/api/conversations/" + acmeConvId + "/messages")
                        .header("Authorization", "Bearer " + acmeOperator)
                        .header("X-Idempotency-Key", idemKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("content", "Create a low priority support ticket for invoice copy."))))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/conversations/" + acmeConvId + "/messages")
                        .header("Authorization", "Bearer " + acmeOperator)
                        .header("X-Idempotency-Key", idemKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("content", "Create a low priority support ticket for invoice copy."))))
                .andExpect(status().isOk());
        assertThat(supportTicketRepository.count()).isEqualTo(beforeTickets + 1);

        // Dashboard summary returns real aggregates
        mockMvc.perform(get("/api/dashboard/summary")
                        .header("Authorization", "Bearer " + acmeOperator))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalExecutions").isNumber());
    }

    @Test
    void authenticationRejectsInvalidCredentialsAndMissingToken() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "operator@acme.toolharness.local",
                                "password", "WrongPassword!"
                        ))))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/dashboard/summary"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/dashboard/summary")
                        .header("Authorization", "Bearer invalid.jwt.token"))
                .andExpect(status().isUnauthorized());
    }
}
