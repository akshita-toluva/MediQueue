package com.mediqueue.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name="appointments", indexes = {
        @Index(name = "idx_appointments_doctor_status", columnList = "doctor_id, status"),
        @Index(name = "idx_appointments_patient_id", columnList = "patient_id"),
        @Index(name = "idx_appointments_status_booked_at", columnList = "status, booked_at")
})
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class Appointment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name="patient_id",nullable = false)
    private User patient;

    @ManyToOne
    @JoinColumn(name="doctor_id",nullable = false)
    private Doctor doctor;

    @Column(nullable = false)
    private String department;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Priority priority;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AppointmentStatus status;

    @Column(name="queue_position")
    private int queuePosition;

    @Column(name="booked_at")
    private LocalDateTime bookedAt;

    @Column(name = "symptoms", length = 500)
    private String symptoms;

    @Column(name = "red_flags", length = 200)
    private String redFlags;     // e.g. "HEAVY_BLEEDING,SEVERE_PAIN"; null = none ticked

    @Column(name = "consultation_started_at")
    private LocalDateTime consultationStartedAt;

    @Column(name = "consultation_ended_at")
    private LocalDateTime consultationEndedAt;

    @Column(name = "escalated_at")
    private LocalDateTime escalatedAt;

    @PrePersist
    public void prePersist() {
        this.bookedAt = LocalDateTime.now();
        if (this.status == null) {
            this.status = AppointmentStatus.PENDING;
        }
    }

}
