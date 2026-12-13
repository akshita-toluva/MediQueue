package com.mediqueue.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

// One row per AI tool call. Append-only: written once, never updated or deleted.
@Entity
@Table(name = "admin_tool_audit",
        indexes = @Index(name = "idx_admin_tool_audit_created", columnList = "created_at"))
@Getter @NoArgsConstructor @AllArgsConstructor @Builder
public class AdminToolAudit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // Plain id, not @ManyToOne: the audit only needs WHO, and this avoids loading the User row.
    @Column(name = "admin_user_id", nullable = false)
    private Long adminUserId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private ToolChannel channel;

    @Column(name = "tool_name", nullable = false, length = 60)
    private String toolName;

    @Column(length = 1000)
    private String arguments;          // JSON sent by the AI, cut to 1000 chars

    @Column(nullable = false)
    private boolean success;

    @Column(name = "error_message", length = 500)
    private String errorMessage;

    @Column(name = "duration_ms", nullable = false)
    private long durationMs;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = LocalDateTime.now();
    }
}