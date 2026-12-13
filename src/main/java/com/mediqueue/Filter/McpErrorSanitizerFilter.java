package com.mediqueue.Filter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

// Spring AI's MCP transport serialises the whole exception (with stackTrace) on a malformed request.
// This filter replaces such a body with a plain JSON-RPC error, so no internals leak.
@Component
public class McpErrorSanitizerFilter extends OncePerRequestFilter {

    private static final String SAFE_ERROR =
            "{\"jsonrpc\":\"2.0\",\"id\":null,\"error\":{\"code\":-32600,\"message\":\"Invalid request\"}}";

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/mcp");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        ContentCachingResponseWrapper wrapped = new ContentCachingResponseWrapper(response);
        chain.doFilter(request, wrapped);

        String body = new String(wrapped.getContentAsByteArray(), StandardCharsets.UTF_8);
        if (wrapped.getStatus() >= 400 && body.contains("\"stackTrace\"")) {
            wrapped.resetBuffer();
            wrapped.setContentType("application/json");
            wrapped.getWriter().write(SAFE_ERROR);
            wrapped.getWriter().flush();
        }
        wrapped.copyBodyToResponse();
    }
}