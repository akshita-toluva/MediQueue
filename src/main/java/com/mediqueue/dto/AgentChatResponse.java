package com.mediqueue.dto;

// The AI's answer, plus a reminder that it can be wrong.
public record AgentChatResponse(String answer, String disclaimer) {
}