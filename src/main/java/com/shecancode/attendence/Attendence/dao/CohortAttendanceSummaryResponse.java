package com.shecancode.attendence.Attendence.dao;

import com.shecancode.attendence.Attendence.Enum.AlertType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CohortAttendanceSummaryResponse {
    private UUID programId;
    private UUID cohortId;
    private String cohortNumber;
    private List<StudentSummary> students;

    /** attendance counts the class days of the student's group during their enrolment. */
    public record StudentSummary(
            UUID studentId,
            String studentName,
            String studentProfilePictureUrl,
            UUID groupId,
            String groupName,
            UUID trackId,
            String trackName,
            AttendanceSummaryDto attendance,
            List<AlertType> activeAlerts
    ) {}
}
