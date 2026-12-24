package com.shecancode.attendence.Attendence.dao;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.LocalTime;
import java.util.UUID;
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AttendanceResponse {

    private UUID attendanceId;
    private UUID sessionId;

    private UUID studentId;
    private String studentName;
    // The student's profile picture (null when none uploaded).
    private String studentProfilePictureUrl;

    private UUID cohortId;
    private String cohortNumber;

    private UUID programId;
    private String programName;

    private String attendanceStatus;

    // Wall-clock arrival time in the programme's timezone, "HH:mm:ss"; null for absences or when not recorded.
    private LocalTime checkInTime;

    private String remarks;
    private LocalDate attendanceRecordedDate;

    private LocalDate graduationDate;
    private Integer daysRemainingUntilGraduation;

    private UUID recordedById;
    private String recordedByName;

    // With an explicit offset in the programme's timezone, e.g. 2026-12-08T23:41:00+02:00.
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;

}
