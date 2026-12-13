package com.mediqueue.ai.agent;

import com.mediqueue.Service.AdminToolAuditWriter;
import com.mediqueue.dsaLayer.RateLimiter;
import com.mediqueue.entity.AdminToolAudit;
import com.mediqueue.entity.Role;
import com.mediqueue.entity.ToolChannel;
import com.mediqueue.entity.User;
import com.mediqueue.exception.RateLimitExceededException;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.metadata.ToolMetadata;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Duration;

// Wraps ONE tool. Every call (in-app chat or MCP) goes through here, so:
//   1) only an ADMIN can run it (checked again, even though the endpoints already check),
//   2) max N calls per minute per admin,
//   3) exactly one audit row per call, success OR failure.
public class AuditingToolCallback implements ToolCallback {

    // The in-app chat puts this key in the ToolContext. MCP calls never have it.
    public static final String CHANNEL_KEY = "mediqueue.channel";

    private static final int MAX_ARGS = 1000;
    private static final int MAX_ERROR = 500;

    private final ToolCallback delegate;
    private final AdminToolAuditWriter auditWriter;
    private final RateLimiter rateLimiter;
    private final int callsPerMinute;

    public AuditingToolCallback(ToolCallback delegate, AdminToolAuditWriter auditWriter,
                                RateLimiter rateLimiter, int callsPerMinute) {
        this.delegate = delegate;
        this.auditWriter = auditWriter;
        this.rateLimiter = rateLimiter;
        this.callsPerMinute = callsPerMinute;
    }

    // Name, description, parameters: shown to the AI unchanged
    @Override
    public ToolDefinition getToolDefinition() {
        return delegate.getToolDefinition();
    }

    @Override
    public ToolMetadata getToolMetadata() {
        return delegate.getToolMetadata();
    }

    @Override
    public String call(String toolInput) {
        return call(toolInput, null);
    }

    @Override
    public String call(String toolInput, ToolContext toolContext) {
        User user = currentUser();                 // no login at all → refused, nothing to audit
        ToolChannel channel = channelOf(toolContext);
        long start = System.nanoTime();
        try {
            if (user.getRole() != Role.ADMIN) {
                throw new AccessDeniedException("AI tools are for ADMIN only");
            }
            RateLimiter.Decision d = rateLimiter.tryConsume(
                    "agent-tools:user:" + user.getId(), callsPerMinute, Duration.ofMinutes(1));
            if (!d.allowed()) {
                throw new RateLimitExceededException(
                        "Too many AI tool calls. Try again in " + d.retryAfterSeconds() + "s.",
                        d.retryAfterSeconds());
            }
            String result = delegate.call(toolInput);   // the real (read-only) tool
            audit(user, channel, toolInput, true, null, start);
            return result;
        } catch (RuntimeException e) {
            audit(user, channel, toolInput, false, e.getMessage(), start);
            throw e;   // the AI (or MCP client) still gets the error
        }
    }

    private User currentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof User u)) {
            throw new AuthenticationCredentialsNotFoundException("AI tools need a logged-in user");
        }
        return u;
    }

    private static ToolChannel channelOf(ToolContext ctx) {
        boolean inApp = ctx != null && ctx.getContext() != null
                && ToolChannel.IN_APP.name().equals(ctx.getContext().get(CHANNEL_KEY));
        return inApp ? ToolChannel.IN_APP : ToolChannel.MCP;
    }

    private void audit(User user, ToolChannel channel, String args, boolean ok, String error, long startNanos) {
        auditWriter.save(AdminToolAudit.builder()
                .adminUserId(user.getId())
                .channel(channel)
                .toolName(delegate.getToolDefinition().name())
                .arguments(cut(args, MAX_ARGS))
                .success(ok)
                .errorMessage(cut(error, MAX_ERROR))
                .durationMs((System.nanoTime() - startNanos) / 1_000_000)
                .build());
    }

    private static String cut(String s, int max) {
        return (s == null || s.length() <= max) ? s : s.substring(0, max);
    }
}