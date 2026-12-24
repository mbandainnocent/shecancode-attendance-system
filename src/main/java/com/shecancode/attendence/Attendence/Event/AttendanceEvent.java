package com.shecancode.attendence.Attendence.Event;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.shecancode.attendence.Attendence.Enum.AttendanceStatus;
import lombok.*;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

@Builder
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class AttendanceEvent {

    // The attendance record's revision (1 when created, +1 per change): consumers keep the
    // highest version they have seen for each attendanceId.

    private int version;

    private UUID eventId;

    private UUID attendanceId;

    private UUID studentId;

    private UUID cohortId;

    private UUID programId;



    // The group the register was taken for, the student's track, the session
    // and the name of whoever took the register (the trainer shown for unmarked days).
    private UUID groupId;

    private UUID trackId;

    private UUID sessionId;

    private String sessionTrainerName;

    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
    private LocalDate attendanceDate;

    private AttendanceStatus attendanceStatus;

    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "HH:mm:ss")
    private LocalTime checkInTime;

    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private Instant timestamp;
}
