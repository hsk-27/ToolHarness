package com.toolharness.config;

import com.toolharness.domain.DemonstrationOrder;
import com.toolharness.domain.DemonstrationOrderRepository;
import com.toolharness.policy.Policy;
import com.toolharness.policy.PolicyRepository;
import com.toolharness.policy.PolicyRuleType;
import com.toolharness.tenant.Tenant;
import com.toolharness.tenant.TenantRepository;
import com.toolharness.tool.OperationType;
import com.toolharness.tool.RiskLevel;
import com.toolharness.tool.ToolCategory;
import com.toolharness.tool.ToolDefinition;
import com.toolharness.tool.ToolDefinitionRepository;
import com.toolharness.user.Role;
import com.toolharness.user.User;
import com.toolharness.user.UserRepository;
import java.math.BigDecimal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Seeds demonstration tenants, development user accounts, tools, policies, and orders.
 * Restricted strictly to the 'dev' Spring profile so default accounts never exist in production.
 */
@Component
@Profile("dev")
public class DevDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DevDataSeeder.class);

    private final ToolHarnessProperties properties;
    private final TenantRepository tenantRepository;
    private final UserRepository userRepository;
    private final ToolDefinitionRepository toolRepository;
    private final PolicyRepository policyRepository;
    private final DemonstrationOrderRepository orderRepository;
    private final PasswordEncoder passwordEncoder;

    public DevDataSeeder(
            ToolHarnessProperties properties,
            TenantRepository tenantRepository,
            UserRepository userRepository,
            ToolDefinitionRepository toolRepository,
            PolicyRepository policyRepository,
            DemonstrationOrderRepository orderRepository,
            PasswordEncoder passwordEncoder
    ) {
        this.properties = properties;
        this.tenantRepository = tenantRepository;
        this.userRepository = userRepository;
        this.toolRepository = toolRepository;
        this.policyRepository = policyRepository;
        this.orderRepository = orderRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!properties.seed().enabled()) {
            return;
        }
        if (tenantRepository.findBySlug("acme-corp").isPresent()) {
            return;
        }

        log.info("Seeding ToolHarness development tenant, accounts, tools, policies, and demo orders...");

        Tenant acme = new Tenant(null, "acme-corp", "Acme Corp");
        acme = tenantRepository.save(acme);

        createUser(acme, "admin", "admin@acme.toolharness.local", "Admin@1234", "Alex Mercer (Admin)", Role.ADMIN, true);
        createUser(acme, "operator", "operator@acme.toolharness.local", "Operator@1234", "Jordan Lee (Operator)", Role.OPERATOR, false);
        createUser(acme, "approver", "approver@acme.toolharness.local", "Approver@1234", "Morgan Vance (Approver)", Role.APPROVER, true);
        createUser(acme, "viewer", "viewer@acme.toolharness.local", "Viewer@1234", "Casey Park (Viewer)", Role.VIEWER, false);

        seedToolsForTenant(acme);
        seedPoliciesForTenant(acme);

        createOrder(acme, "ORD-1001", "Alice Johnson", "alice@example.com", "DELIVERED", new BigDecimal("649.00"), "USD", "2x Ergonomic Keyboard, 1x USB-C Hub");
        createOrder(acme, "ORD-1002", "Marcus Vance", "marcus@example.com", "SHIPPED", new BigDecimal("1299.00"), "USD", "1x 4K Studio Monitor");
        createOrder(acme, "ORD-1003", "Priya Nair", "priya@example.com", "PROCESSING", new BigDecimal("185.50"), "USD", "3x Mechanical Switch Pack");

        // Second tenant for verifying multi-tenant isolation
        Tenant globex = new Tenant(null, "globex-inc", "Globex Inc");
        globex = tenantRepository.save(globex);
        createUser(globex, "admin", "admin@globex.toolharness.local", "Globex@1234", "Hank Scorpio (Globex Admin)", Role.ADMIN, true);
        createOrder(globex, "ORD-2001", "Globex Client", "client@globex.example", "DELIVERED", new BigDecimal("420.00"), "USD", "1x Enterprise Gateway");
        seedToolsForTenant(globex);
        seedPoliciesForTenant(globex);

        log.info("Development data seeding completed.");
    }

    private void createUser(Tenant tenant, String username, String email, String rawPassword, String fullName, Role role, boolean canApprove) {
        User u = new User();
        u.setTenant(tenant);
        u.setUsername(username);
        u.setEmail(email);
        u.setPasswordHash(passwordEncoder.encode(rawPassword));
        u.setFullName(fullName);
        u.setRole(role);
        u.setCanApprove(canApprove);
        u.setActive(true);
        userRepository.save(u);
    }

    private void seedToolsForTenant(Tenant tenant) {
        ToolDefinition lookupOrder = new ToolDefinition();
        lookupOrder.setTenantId(tenant.getId());
        lookupOrder.setName("lookup_order");
        lookupOrder.setDisplayName("Lookup Order");
        lookupOrder.setDescription("Retrieve order details from the tenant's demonstration order database (read-only).");
        lookupOrder.setCategory(ToolCategory.READ);
        lookupOrder.setOperationType(OperationType.READ);
        lookupOrder.setRiskLevel(RiskLevel.LOW);
        lookupOrder.setInputSchema("""
                {
                  "type": "object",
                  "properties": {
                    "orderId": {
                      "type": "string",
                      "minLength": 3,
                      "maxLength": 64,
                      "description": "Order identifier such as ORD-1001"
                    }
                  },
                  "required": ["orderId"],
                  "additionalProperties": false
                }""");
        lookupOrder.setRequiresApproval(false);
        lookupOrder.setEnabled(true);
        lookupOrder.setExecutorKey("lookup_order");
        toolRepository.save(lookupOrder);

        ToolDefinition createTicket = new ToolDefinition();
        createTicket.setTenantId(tenant.getId());
        createTicket.setName("create_support_ticket");
        createTicket.setDisplayName("Create Support Ticket");
        createTicket.setDescription("Create a persisted customer support ticket in the application database.");
        createTicket.setCategory(ToolCategory.WRITE);
        createTicket.setOperationType(OperationType.WRITE);
        createTicket.setRiskLevel(RiskLevel.MEDIUM);
        createTicket.setInputSchema("""
                {
                  "type": "object",
                  "properties": {
                    "title": { "type": "string", "minLength": 3, "maxLength": 200 },
                    "description": { "type": "string", "minLength": 5, "maxLength": 2000 },
                    "priority": { "type": "string", "enum": ["LOW", "MEDIUM", "HIGH", "URGENT"] }
                  },
                  "required": ["title", "description", "priority"],
                  "additionalProperties": false
                }""");
        createTicket.setRequiresApproval(false);
        createTicket.setEnabled(true);
        createTicket.setExecutorKey("create_support_ticket");
        toolRepository.save(createTicket);

        ToolDefinition requestRefund = new ToolDefinition();
        requestRefund.setTenantId(tenant.getId());
        requestRefund.setName("request_refund");
        requestRefund.setDisplayName("Request Refund (Simulated)");
        requestRefund.setDescription("Create a simulated refund request for a demonstration order. Requires human approval.");
        requestRefund.setCategory(ToolCategory.FINANCIAL);
        requestRefund.setOperationType(OperationType.WRITE);
        requestRefund.setRiskLevel(RiskLevel.HIGH);
        requestRefund.setInputSchema("""
                {
                  "type": "object",
                  "properties": {
                    "orderId": { "type": "string", "minLength": 3, "maxLength": 64 },
                    "amount": { "type": "number", "exclusiveMinimum": 0, "maximum": 10000 },
                    "reason": { "type": "string", "minLength": 3, "maxLength": 500 }
                  },
                  "required": ["orderId", "amount", "reason"],
                  "additionalProperties": false
                }""");
        requestRefund.setRequiresApproval(true);
        requestRefund.setEnabled(true);
        requestRefund.setExecutorKey("request_refund");
        requestRefund.setConstraintsJson("{\"simulated\":true}");
        toolRepository.save(requestRefund);

        ToolDefinition deleteCustomer = new ToolDefinition();
        deleteCustomer.setTenantId(tenant.getId());
        deleteCustomer.setName("delete_customer");
        deleteCustomer.setDisplayName("Delete Customer (Prohibited)");
        deleteCustomer.setDescription("Destructive administrative operation prohibited by default tenant policy.");
        deleteCustomer.setCategory(ToolCategory.ADMINISTRATIVE);
        deleteCustomer.setOperationType(OperationType.WRITE);
        deleteCustomer.setRiskLevel(RiskLevel.CRITICAL);
        deleteCustomer.setInputSchema("""
                {
                  "type": "object",
                  "properties": {
                    "customerId": { "type": "string", "minLength": 3, "maxLength": 64 },
                    "reason": { "type": "string", "minLength": 3, "maxLength": 500 }
                  },
                  "required": ["customerId"],
                  "additionalProperties": false
                }""");
        deleteCustomer.setRequiresApproval(true);
        deleteCustomer.setEnabled(true);
        deleteCustomer.setExecutorKey(null);
        toolRepository.save(deleteCustomer);
    }

    private void seedPoliciesForTenant(Tenant tenant) {
        createPolicy(tenant, "prohibit-delete-customer",
                "Explicitly prohibits destructive customer deletion operations.",
                10, PolicyRuleType.TOOL_PROHIBITED, "delete_customer", null, null,
                "{\"prohibited\":true}");

        createPolicy(tenant, "max-refund-amount",
                "Caps simulated refund requests at 1000.00 and requires approval above 0.00.",
                20, PolicyRuleType.MAX_AMOUNT, "request_refund", null, null,
                "{\"maxAmount\":1000.00,\"requireApprovalAbove\":0.00}");

        createPolicy(tenant, "refund-approval-required",
                "Requires human approval for all financial refund actions.",
                30, PolicyRuleType.APPROVAL_REQUIRED, "request_refund", null, null,
                "{\"requireApproval\":true}");

        createPolicy(tenant, "default-risk-threshold",
                "Auto-allows up to MEDIUM risk when permitted; denies CRITICAL risk operations.",
                40, PolicyRuleType.RISK_THRESHOLD, null, null, null,
                "{\"maxAutoApproveRisk\":\"MEDIUM\",\"denyAtOrAboveRisk\":\"CRITICAL\"}");

        createPolicy(tenant, "allowed-initiator-roles",
                "Restricts AI tool initiation to ADMIN and OPERATOR roles.",
                50, PolicyRuleType.ROLE_ALLOWED, null, null, null,
                "{\"allowedRoles\":[\"ADMIN\",\"OPERATOR\"]}");
    }

    private void createPolicy(
            Tenant tenant,
            String name,
            String description,
            int priority,
            PolicyRuleType ruleType,
            String toolName,
            Role role,
            RiskLevel riskLevel,
            String configJson
    ) {
        Policy p = new Policy();
        p.setTenantId(tenant.getId());
        p.setName(name);
        p.setDescription(description);
        p.setEnabled(true);
        p.setPriority(priority);
        p.setRuleType(ruleType);
        p.setApplicableToolName(toolName);
        p.setApplicableRole(role);
        p.setRiskLevel(riskLevel);
        p.setConfigJson(configJson);
        p.setVersion(1);
        policyRepository.save(p);
    }

    private void createOrder(
            Tenant tenant,
            String orderNumber,
            String customerName,
            String customerEmail,
            String status,
            BigDecimal totalAmount,
            String currency,
            String itemsSummary
    ) {
        DemonstrationOrder order = new DemonstrationOrder();
        order.setTenantId(tenant.getId());
        order.setOrderNumber(orderNumber);
        order.setCustomerName(customerName);
        order.setCustomerEmail(customerEmail);
        order.setStatus(status);
        order.setTotalAmount(totalAmount);
        order.setCurrency(currency);
        order.setItemsSummary(itemsSummary);
        orderRepository.save(order);
    }
}
