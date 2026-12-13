package com.mediqueue.controller;

import com.mediqueue.ai.agent.AdminAgentService;
import com.mediqueue.dto.AgentChatRequest;
import com.mediqueue.dto.AgentChatResponse;
import com.mediqueue.entity.User;
import com.mediqueue.exception.AiUnavailableException;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/admin/agent")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")   // same class-level guard as AdminController
public class AdminAgentController {

    private final AdminAgentService agentService;

    // POST /api/admin/agent/chat  { "question": "Which department had the most no-shows this month?" }
    @PostMapping("/chat")
    public ResponseEntity<AgentChatResponse> chat(@Valid @RequestBody AgentChatRequest request,
                                                  @AuthenticationPrincipal User admin) {
        return ResponseEntity.ok(agentService.ask(admin.getId(), request.question()));
    }

    // Local handler wins over GlobalExceptionHandler, whose AI message is about diet suggestions.
    @ExceptionHandler(AiUnavailableException.class)
    public ResponseEntity<Map<String, String>> aiUnavailable(AiUnavailableException ex) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Map.of("error", "The analytics assistant is unavailable right now. The dashboard still works."));
    }
}