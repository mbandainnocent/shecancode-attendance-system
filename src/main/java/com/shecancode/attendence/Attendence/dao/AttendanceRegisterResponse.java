package com.shecancode.attendence.Attendence.dao;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Result of saving a register: what was saved, what was skipped and why, and any alerts raised. */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AttendanceRegisterResponse {
    private UUID sessionId;
    private UUID programId;
    private UUID cohortId;
    private UUID groupId;
    private String groupName;
    private LocalDate sessionDate;
    private String takenByName;
    // Profile picture of whoever took the register (null when none).
    private String takenByProfilePictureUrl;
    // The register's revision (0 = no register yet). Send it back as If-Match (or expectedRevision)
    // when saving, to be refused with 412 instead of overwriting someone else's changes.
    private long revision;

    private List<AttendanceResponse> records;
    private List<SkippedStudent> skipped;
    private List<AttendanceAlertResponse> alertsRaised;
}
