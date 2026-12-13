package com.mediqueue.ai.agent;

import com.mediqueue.Service.AdminToolAuditWriter;
import com.mediqueue.dsaLayer.RateLimiter;
import com.mediqueue.entity.AdminToolAudit;
import com.mediqueue.entity.Role;
import com.mediqueue.entity.ToolChannel;
import com.mediqueue.entity.User;
import com.mediqueue.exception.RateLimitExceededException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AuditingToolCallbackTest {

    ToolCallback delegate = mock(ToolCallback.class);
    AdminToolAuditWriter writer = mock(AdminToolAuditWriter.class);
    RateLimiter rateLimiter = mock(RateLimiter.class);
    AuditingToolCallback callback = new AuditingToolCallback(delegate, writer, rateLimiter, 60);

    @BeforeEach
    void setUp() {
        ToolDefinition def = mock(ToolDefinition.class);
        when(def.name()).thenReturn("noShowRates");
        when(delegate.getToolDefinition()).thenReturn(def);
        when(rateLimiter.tryConsume(anyString(), anyInt(), any())).thenReturn(new RateLimiter.Decision(true, 0));
    }

    @AfterEach
    void clearLogin() {
        SecurityContextHolder.clearContext();
    }

    private void loginAs(long id, Role role) {
        User u = User.builder().id(id).name("t").email("t@test").password("x").role(role).build();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(u, null, u.getAuthorities()));
    }

    private AdminToolAudit onlyAuditRow() {
        ArgumentCaptor<AdminToolAudit> row = ArgumentCaptor.forClass(AdminToolAudit.class);
        verify(writer, times(1)).save(row.capture());   // EXACTLY one row per call
        return row.getValue();
    }

    @Test
    void successfulMcpCallWritesExactlyOneSuccessRow() {
        loginAs(208, Role.ADMIN);
        when(delegate.call("{\"days\":30}")).thenReturn("[]");

        assertEquals("[]", callback.call("{\"days\":30}"));

        AdminToolAudit row = onlyAuditRow();
        assertEquals(208L, row.getAdminUserId());
        assertEquals(ToolChannel.MCP, row.getChannel());
        assertEquals("noShowRates", row.getToolName());
        assertEquals("{\"days\":30}", row.getArguments());
        assertTrue(row.isSuccess());
        assertNull(row.getErrorMessage());
    }

    @Test
    void inAppCallIsAuditedAsInApp() {
        loginAs(208, Role.ADMIN);
        when(delegate.call(anyString())).thenReturn("[]");

        callback.call("{\"days\":7}",
                new ToolContext(Map.of(AuditingToolCallback.CHANNEL_KEY, ToolChannel.IN_APP.name())));

        assertEquals(ToolChannel.IN_APP, onlyAuditRow().getChannel());
    }

    @Test
    void failingToolIsAuditedAsFailureAndErrorStillReachesCaller() {
        loginAs(208, Role.ADMIN);
        when(delegate.call(anyString())).thenThrow(new IllegalArgumentException("days must be between 1 and 90"));

        assertThrows(IllegalArgumentException.class, () -> callback.call("{\"days\":500}"));

        AdminToolAudit row = onlyAuditRow();
        assertFalse(row.isSuccess());
        assertEquals("days must be between 1 and 90", row.getErrorMessage());
    }

    @Test
    void patientIsRefusedAndTheAttemptIsAudited() {
        loginAs(5, Role.PATIENT);

        assertThrows(AccessDeniedException.class, () -> callback.call("{\"days\":30}"));

        verify(delegate, never()).call(anyString());   // the real tool never ran
        AdminToolAudit row = onlyAuditRow();
        assertEquals(5L, row.getAdminUserId());
        assertFalse(row.isSuccess());
    }

    @Test
    void noLoginAtAllIsRefusedBeforeAnything() {
        assertThrows(AuthenticationCredentialsNotFoundException.class, () -> callback.call("{\"days\":30}"));
        verify(delegate, never()).call(anyString());
        verifyNoInteractions(writer);   // no user id to record
    }

    @Test
    void rateLimitedCallIsRefusedAndAudited() {
        loginAs(208, Role.ADMIN);
        when(rateLimiter.tryConsume(anyString(), anyInt(), any())).thenReturn(new RateLimiter.Decision(false, 12));

        assertThrows(RateLimitExceededException.class, () -> callback.call("{\"days\":30}"));

        verify(delegate, never()).call(anyString());
        assertFalse(onlyAuditRow().isSuccess());
    }
}