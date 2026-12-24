package com.shecancode.attendence.Attendence.dao;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.shecancode.attendence.Attendence.Enum.ProgressColor;
import com.shecancode.attendence.Attendence.Service.AttendanceScore;

import java.time.YearMonth;
import java.util.List;

/**
 * A student's score. effectiveAbsences = absent + absentCommunicated + unmarked +
 * floor(lates / 3), counted per month; each month equals what the stipend charges.
 */
public record AttendanceSummaryDto(
        int classDays,
        int sessionsRecorded,
        int present,
        int late,
        int absent,
        int absentCommunicated,
        int unmarked,
        int effectiveAbsences,
        int consecutiveAbsences,
        double attendancePoints,
        double attendancePercentage,
        ProgressColor color,
        List<MonthSummary> months
) {
    public record MonthSummary(
            @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM") YearMonth month,
            int classDays,
            int present,
            int late,
            int absent,
            int absentCommunicated,
            int unmarked,
            int effectiveAbsences,
            double attendancePercentage
    ) {
        public static MonthSummary of(AttendanceScore.MonthScore m) {
            var t = m.tally();
            return new MonthSummary(m.month(), t.classDays(), t.present(), t.late(), t.absent(),
                    t.absentCommunicated(), t.unmarked(), t.effectiveAbsences(), t.percentage());
        }
    }

    public static AttendanceSummaryDto of(AttendanceScore score) {
        return new AttendanceSummaryDto(score.classDays(), score.sessionsRecorded(), score.present(), score.late(),
                score.absent(), score.absentCommunicated(), score.unmarked(), score.effectiveAbsences(),
                score.consecutiveAbsences(), score.pointsKept(), score.percentage(), score.color(),
                score.months().stream().map(MonthSummary::of).toList());
    }
}
