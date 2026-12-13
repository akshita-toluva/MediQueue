package com.mediqueue.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// The admin's question. Capped so nobody sends a 50-page prompt.
public record AgentChatRequest(@NotBlank @Size(max = 1000) String question) {
}