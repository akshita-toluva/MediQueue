package com.mediqueue.dto;

import com.mediqueue.entity.RedFlag;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.HashSet;
import java.util.Set;

@Data
public class AppointmentRequest {

    @NotNull(message="Doctor_id should not be null")
    private Long doctorId;

    /*@NotBlank(message = "Department is required")
    private String department;*/

    @NotBlank(message = "Please describe your symptoms")
    @Size(max = 500)
    private String symptomDescription;
    // Red-flag checklist answers; empty = none ticked. An unknown value -> 400 (existing handler)
    private Set<RedFlag> redFlags = new HashSet<>();
}
