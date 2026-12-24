package com.shecancode.attendence.Attendence.dao;

import com.shecancode.attendence.Attendence.Enum.ProgressColor;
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
public class StudentAttendanceHistoryResponse {
    private UUID studentId;
    private String studentName;
    // The student's profile picture (null when none uploaded).
    private String studentProfilePictureUrl;
    private UUID programId;
    private UUID cohortId;

    private UUID groupId;
    private String groupName;
    private UUID trackId;
    private String trackName;
    // Days the student's group met during the student's enrolment.
    private int classDays;
    private int sessionsRecorded;
    private int absent;
    private int absentCommunicated;
    private int late;
    // Class days with no record: counted as absences.
    private int unmarked;
    private int effectiveAbsences;
    private int consecutiveAbsences;
    // Month by month; each month matches the stipend for it.
    private List<AttendanceSummaryDto.MonthSummary> months;
    private double attendancePoints;
    private double attendancePercentage;
    private ProgressColor color;

    // Newest first.
    private List<AttendanceResponse> records;
}
