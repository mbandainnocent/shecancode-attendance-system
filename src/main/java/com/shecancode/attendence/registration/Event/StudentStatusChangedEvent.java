package com.shecancode.attendence.registration.Event;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Emitted on topic student-status-events when a student drops out. version is the
 * student's status version, so consumers can ignore stale events; effectiveDate is
 * the last day of enrolment.
 */
@Builder
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class StudentStatusChangedEvent {
    private int version;
    private UUID eventId;
    private UUID studentId;
    // The stipend service knows ACTIVE and DROPPED_OUT.
    private String status;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
    private LocalDate effectiveDate;
    private Instant timestamp;
}
