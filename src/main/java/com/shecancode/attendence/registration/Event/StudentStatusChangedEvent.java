package com.shecancode.attendence.registration.Event;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Emitted on topic student-status-events when a student drops out (status DROPPED_OUT)
 * or is deleted (status {@value #DELETED}). version is the student's status version, so
 * consumers can ignore stale events; effectiveDate is the last day of enrolment (null
 * for DELETED).
 */
@Builder
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class StudentStatusChangedEvent {
    /** Status sent when an administrator deletes the student. */
    public static final String DELETED = "DELETED";

    private int version;
    private UUID eventId;
    private UUID studentId;
    // The stipend service knows ACTIVE, DROPPED_OUT and DELETED.
    private String status;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
    private LocalDate effectiveDate;
    private Instant timestamp;
}
