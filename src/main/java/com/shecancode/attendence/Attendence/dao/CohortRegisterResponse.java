package com.shecancode.attendence.Attendence.dao;

import com.shecancode.attendence.Attendence.Enum.AttendanceStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

/**
 * The register for a cohort on a date, listing every enrolled student.
 * Students not marked yet have a null status, so the UI can pre-fill the form.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CohortRegisterResponse {
    // Null when nobody has taken attendance for this date yet.
    private UUID sessionId;
    private UUID programId;
    private UUID cohortId;
    private UUID groupId;
    private String groupName;
    private LocalDate sessionDate;
    private String takenByName;
    // Profile picture of whoever took the register (null when none, or not taken yet).
    private String takenByProfilePictureUrl;
    // The register's revision (0 = no register yet). Send it back as If-Match (or expectedRevision)
    // when saving, to be refused with 412 instead of overwriting someone else's changes.
    private long revision;
    private List<Entry> entries;

    public record Entry(
            UUID studentId,
            String studentName,
            String studentProfilePictureUrl,
            UUID trackId,
            String trackName,
            UUID attendanceId,
            AttendanceStatus attendanceStatus,
            LocalTime checkInTime,
            String remarks
    ) {}
}
