package com.mediqueue.config;

import com.mediqueue.Service.AdminToolAuditWriter;
import com.mediqueue.ai.agent.AdminAnalyticsTools;
import com.mediqueue.ai.agent.AuditingToolCallback;
import com.mediqueue.dsaLayer.RateLimiter;
import org.springframework.ai.mcp.customizer.McpStatelessSyncServerCustomizer;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Arrays;
import java.util.List;

@Configuration
public class AdminToolsConfig {

    // THE single list of AI tools. The MCP server picks up every ToolCallbackProvider bean
    // automatically, and the in-app chat injects this same bean → both doors use the same
    // wrapped (audited, admin-only, rate-limited) tools.
    @Bean
    public ToolCallbackProvider adminAnalyticsToolCallbacks(
            AdminAnalyticsTools tools,
            AdminToolAuditWriter auditWriter,
            RateLimiter rateLimiter,
            @Value("${mediqueue.rate-limit.agent-tools.per-minute:60}") int callsPerMinute) {

        ToolCallback[] raw = MethodToolCallbackProvider.builder()
                .toolObjects(tools)          // reads the @Tool methods
                .build()
                .getToolCallbacks();

        List<ToolCallback> audited = Arrays.stream(raw)
                .map(cb -> (ToolCallback) new AuditingToolCallback(cb, auditWriter, rateLimiter, callsPerMinute))
                .toList();

        return ToolCallbackProvider.from(audited);
    }

    // By default the MCP server runs each tool on a background thread, where Spring Security
    // can't see who is logged in. immediateExecution(true) runs it on the request thread,
    // so the wrapper knows which admin made the call.
    @Bean
    public McpStatelessSyncServerCustomizer runToolsOnRequestThread() {
        return spec -> spec.immediateExecution(true);
    }
}