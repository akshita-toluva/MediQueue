package com.mediqueue.dto;

import com.mediqueue.entity.Priority;
import java.time.LocalDateTime;
import java.util.List;

public record DoctorQueueItem(
        Long appointmentId,
        String patientName,
        String symptoms,
        List<String> redFlags,       // labels, e.g. ["Heavy or non-stop bleeding"]
        Priority priority,
        int queuePosition,
        LocalDateTime bookedAt,
        LocalDateTime consultationStartedAt) {

}