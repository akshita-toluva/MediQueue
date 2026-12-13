package com.mediqueue.ai.agent;

import com.mediqueue.Util.JwtUtil;
import com.mediqueue.entity.AdminToolAudit;
import com.mediqueue.entity.Role;
import com.mediqueue.entity.ToolChannel;
import com.mediqueue.entity.User;
import com.mediqueue.repository.AdminToolAuditRepository;
import com.mediqueue.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import com.mediqueue.Filter.McpErrorSanitizerFilter;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// INTEGRATION test: real Spring app + real security filters + real Postgres. No Gemini call is made.
// Proves: anonymous → 401, PATIENT/DOCTOR → 403 on BOTH doors (chat + MCP),
// and one MCP tool call → exactly one audit row.
@SpringBootTest
class AdminAgentSecurityTest {

    private static final String TOOLS_LIST =
            "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/list\",\"params\":{}}";
    private static final String CALL_NO_SHOWS =
            "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/call\","
                    + "\"params\":{\"name\":\"noShowRates\",\"arguments\":{\"days\":30}}}";
    private static final String QUESTION = "{\"question\":\"Which department is busiest?\"}";

    @Autowired WebApplicationContext context;
    @Autowired UserRepository userRepository;
    @Autowired AdminToolAuditRepository auditRepository;
    @Autowired JwtUtil jwtUtil;
    @Autowired McpErrorSanitizerFilter mcpErrorSanitizerFilter;

    private MockMvc mvc;
    private final String runId = UUID.randomUUID().toString().substring(0, 8);
    private final List<User> createdUsers = new ArrayList<>();
    private User admin;
    private String adminToken, doctorToken, patientToken;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(mcpErrorSanitizerFilter)
                .apply(springSecurity())
                .build();
        admin = saveUser("agent-admin", Role.ADMIN);
        adminToken = jwtUtil.generateToken(admin);
        doctorToken = jwtUtil.generateToken(saveUser("agent-doctor", Role.DOCTOR));
        patientToken = jwtUtil.generateToken(saveUser("agent-patient", Role.PATIENT));
    }

    @AfterEach
    void cleanUp() {
        List<Long> ids = createdUsers.stream().map(User::getId).toList();
        auditRepository.deleteAll(auditRepository.findByAdminUserIdIn(ids));   // children first (FK)
        userRepository.deleteAll(createdUsers);
    }

    // ---- MCP door ----

    @Test
    void mcpWithoutTokenIs401() throws Exception {
        mcp(null, TOOLS_LIST).andExpect(status().isUnauthorized());
    }

    @Test
    void mcpAsPatientIs403() throws Exception {
        mcp(patientToken, TOOLS_LIST).andExpect(status().isForbidden());
    }

    @Test
    void mcpAsDoctorIs403() throws Exception {
        mcp(doctorToken, TOOLS_LIST).andExpect(status().isForbidden());
    }

    @Test
    void mcpAsAdminListsTheFiveTools() throws Exception {
        String body = mcp(adminToken, TOOLS_LIST).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        for (String tool : List.of("departmentLoadToday", "peakBookingHours", "noShowRates",
                "averageWaitTime", "waitTimeEstimateAccuracy")) {
            assertTrue(body.contains(tool), "missing tool: " + tool);
        }
    }

    @Test
    void oneMcpToolCallWritesExactlyOneAuditRow() throws Exception {
        assertEquals(0, auditRepository.countByAdminUserId(admin.getId()));

        mcp(adminToken, CALL_NO_SHOWS).andExpect(status().isOk());

        assertEquals(1, auditRepository.countByAdminUserId(admin.getId()));
        AdminToolAudit row = auditRepository.findByAdminUserIdIn(List.of(admin.getId())).get(0);
        assertEquals(ToolChannel.MCP, row.getChannel());
        assertEquals("noShowRates", row.getToolName());
        assertTrue(row.isSuccess());
    }

    // ---- In-app chat door ----

    @Test
    void chatWithoutTokenIs401() throws Exception {
        chat(null, QUESTION).andExpect(status().isUnauthorized());
    }

    @Test
    void chatAsPatientIs403() throws Exception {
        chat(patientToken, QUESTION).andExpect(status().isForbidden());
    }

    @Test
    void chatAsDoctorIs403() throws Exception {
        chat(doctorToken, QUESTION).andExpect(status().isForbidden());
    }

    @Test
    void adminPassesSecurityAndBlankQuestionIs400() throws Exception {
        // 400 (validation), not 401/403: the admin got through security. No Gemini call is made.
        chat(adminToken, "{\"question\":\"\"}").andExpect(status().isBadRequest());
    }

    // ---- helpers ----

    private ResultActions mcp(String token, String json) throws Exception {
        MockHttpServletRequestBuilder req = post("/api/mcp")
                .contentType(MediaType.APPLICATION_JSON)
                .header("Accept", "application/json, text/event-stream")
                .content(json);
        if (token != null) req.header("Authorization", "Bearer " + token);
        return mvc.perform(req);
    }

    private ResultActions chat(String token, String json) throws Exception {
        MockHttpServletRequestBuilder req = post("/api/admin/agent/chat")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json);
        if (token != null) req.header("Authorization", "Bearer " + token);
        return mvc.perform(req);
    }

    private User saveUser(String prefix, Role role) {
        User u = userRepository.save(User.builder()
                .name(prefix).email(prefix + "." + runId + "@agent.test")
                .password("not-used").role(role).build());
        createdUsers.add(u);
        return u;
    }

    @Test
    void malformedMcpRequestDoesNotLeakStackTrace() throws Exception {
        String body = mcp(adminToken, "{not json").andReturn().getResponse().getContentAsString();
        assertFalse(body.contains("stackTrace"), "stack trace leaked: " + body);
    }
}