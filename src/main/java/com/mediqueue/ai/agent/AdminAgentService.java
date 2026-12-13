package com.mediqueue.ai.agent;

import com.mediqueue.dsaLayer.RateLimiter;
import com.mediqueue.dto.AgentChatResponse;
import com.mediqueue.entity.ToolChannel;
import com.mediqueue.exception.AiUnavailableException;
import com.mediqueue.exception.RateLimitExceededException;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.concurrent.DelegatingSecurityContextExecutorService;
import org.springframework.stereotype.Service;
import org.springframework.ai.chat.model.ChatResponse;
import java.util.Objects;
import java.util.stream.Collectors;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.*;

@Slf4j
@Service
public class AdminAgentService {

    static final String DISCLAIMER =
            "AI-generated summary of MediQueue analytics. It can be wrong: check the dashboard before acting.";

    // The rules the AI must follow. Tools are the ONLY source of numbers.
    static final String SYSTEM_PROMPT = """
            You are MediQueue's analytics assistant for hospital administrators.
            Rules:
            - Answer ONLY questions about MediQueue OPD analytics: today's department load, peak booking hours,
              no-show rates, average actual wait times, and wait-time estimate accuracy.
            - Get every number by calling a tool. Never guess or invent numbers. If a tool returns no data, say so.
            - You cannot change anything. If asked to book, cancel, edit or delete anything, or asked about
              anything else (medical advice, individual patients, coding, general knowledge), reply exactly:
              "I can only answer questions about MediQueue analytics."
            - Tools accept 1 to 90 days. If no period is given, use 30 days. If more than 90 is asked, use 90 and say so.
            - If every department has the same value (for example all zero), say that plainly instead of naming one department.
            - Keep answers short (at most 6 sentences or a short list) and state the time period you used.
            """;

    private final ChatClient chatClient;
    private final ToolCallbackProvider tools;
    private final RateLimiter rateLimiter;
    private final boolean configured;
    private final int timeoutSeconds;
    private final int chatsPerMinute;

    // Worker threads (needed for the time limit) do NOT see who is logged in by default.
    // The Delegating... wrapper copies the admin's security context into the worker,
    // so the audit wrapper can still record which admin asked.
    private final ExecutorService executor =
            new DelegatingSecurityContextExecutorService(Executors.newCachedThreadPool());

    public AdminAgentService(ChatClient.Builder builder,
                             @Qualifier("adminAnalyticsToolCallbacks") ToolCallbackProvider tools,
                             RateLimiter rateLimiter,
                             @Value("${spring.ai.google.genai.api-key}") String apiKey,
                             @Value("${mediqueue.ai.agent.timeout-seconds:30}") int timeoutSeconds,
                             @Value("${mediqueue.rate-limit.agent-chat.per-minute:10}") int chatsPerMinute) {
        this.chatClient = builder.build();
        this.tools = tools;
        this.rateLimiter = rateLimiter;
        this.configured = apiKey != null && !apiKey.isBlank() && !"not-set".equals(apiKey);
        this.timeoutSeconds = timeoutSeconds;
        this.chatsPerMinute = chatsPerMinute;
    }

    public AgentChatResponse ask(Long adminId, String question) {
        if (!configured) {
            throw new AiUnavailableException("GEMINI_API_KEY is not set");
        }
        RateLimiter.Decision d = rateLimiter.tryConsume(
                "agent-chat:user:" + adminId, chatsPerMinute, Duration.ofMinutes(1));
        if (!d.allowed()) {
            throw new RateLimitExceededException(
                    "Too many questions. Try again in " + d.retryAfterSeconds() + "s.", d.retryAfterSeconds());
        }

        Future<String> call = executor.submit(() -> fullText(chatClient.prompt()
                .system(SYSTEM_PROMPT)
                .user(question)
                .toolCallbacks(tools.getToolCallbacks())   // the SAME audited tools that MCP exposes
                .toolContext(Map.of(AuditingToolCallback.CHANNEL_KEY, ToolChannel.IN_APP.name()))
                .call()
                .chatResponse()));

        String text;
        try {
            text = call.get(timeoutSeconds, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            call.cancel(true);
            log.warn("Admin agent timed out after {}s", timeoutSeconds);
            throw new AiUnavailableException("Timed out after " + timeoutSeconds + "s");
        } catch (ExecutionException e) {
            Throwable cause = (e.getCause() != null) ? e.getCause() : e;
            if (cause instanceof RateLimitExceededException rle) {
                throw rle;   // tool-call limit hit → 429, not "AI unavailable"
            }
            log.warn("Admin agent failed", cause);   // full detail: server log only
            throw new AiUnavailableException("The analytics assistant failed. Try again.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AiUnavailableException("Interrupted");
        }
        if (text == null || text.isBlank()) {
            throw new AiUnavailableException("The assistant returned an empty answer");
        }
        return new AgentChatResponse(text.trim(), DISCLAIMER);
    }

    // Gemini can return the answer in several parts; .content() keeps only the first one.
    // Join every part so the admin never sees a half sentence.
    static String fullText(ChatResponse response) {
        if (response == null || response.getResults() == null) {
            return null;
        }
        return response.getResults().stream()
                .map(g -> g.getOutput().getText())
                .filter(Objects::nonNull)
                .collect(Collectors.joining());
    }

    @PreDestroy
    void shutdown() {
        executor.shutdown();
    }
}