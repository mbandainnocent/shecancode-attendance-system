package com.shecancode.attendence.Attendence.Service;

import com.shecancode.attendence.Attendence.Enum.AttendanceStatus;
import com.shecancode.attendence.Attendence.Enum.ProgressColor;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;

/**
 * A student's score under {@link AttendanceRules}, month by month. Lates reset each
 * month, so the program total is the sum of the monthly numbers and each month equals
 * what the stipend service charges for it.
 * <ul>
 *   <li>Percentage = (class days - effective absences) / class days.</li>
 *   <li>GREEN at 85% or more, YELLOW above 60%, RED otherwise.</li>
 *   <li>The streak counts absences of both kinds and unmarked days, newest first.</li>
 * </ul>
 */
public record AttendanceScore(
        int classDays,
        int present,
        int late,
        int absent,
        int absentCommunicated,
        int unmarked,
        int effectiveAbsences,
        int consecutiveAbsences,
        List<MonthScore> months
) {

    public static final int LATES_PER_ABSENCE = AttendanceRules.LATES_PER_ABSENCE;

    public record MonthScore(YearMonth month, AttendanceRules.Tally tally) {
        public int effectiveAbsences() {
            return tally.effectiveAbsences();
        }

        public double percentage() {
            return tally.percentage();
        }
    }

    public static AttendanceScore empty() {
        return of(List.of(), Map.of());
    }

    /**
     * @param classDays days the student's group met within the student's enrolment
     * @param records   the student's statuses by date within the enrolment
     */
    public static AttendanceScore of(Collection<LocalDate> classDays, Map<LocalDate, AttendanceStatus> records) {
        SortedMap<YearMonth, List<LocalDate>> daysByMonth = new TreeMap<>();
        Set<LocalDate> allDays = new TreeSet<>(classDays);
        allDays.addAll(records.keySet());
        allDays.forEach(d -> daysByMonth.computeIfAbsent(YearMonth.from(d), m -> new ArrayList<>()).add(d));

        List<MonthScore> months = new ArrayList<>();
        int present = 0, late = 0, absent = 0, communicated = 0, unmarked = 0, effective = 0;
        for (Map.Entry<YearMonth, List<LocalDate>> month : daysByMonth.entrySet()) {
            Map<LocalDate, AttendanceStatus> monthRecords = new HashMap<>();
            for (LocalDate day : month.getValue()) {
                AttendanceStatus status = records.get(day);
                if (status != null) monthRecords.put(day, status);
            }
            AttendanceRules.Tally tally = AttendanceRules.tally(month.getValue(), monthRecords);
            months.add(new MonthScore(month.getKey(), tally));
            present += tally.present();
            late += tally.late();
            absent += tally.absent();
            communicated += tally.absentCommunicated();
            unmarked += tally.unmarked();
            effective += tally.effectiveAbsences();
        }

        int streak = 0;
        List<LocalDate> newestFirst = new ArrayList<>(allDays);
        Collections.reverse(newestFirst);
        for (LocalDate day : newestFirst) {
            AttendanceStatus status = records.get(day);
            if (status == null || status.isAbsence()) streak++;
            else break;
        }

        return new AttendanceScore(allDays.size(), present, late, absent, communicated, unmarked, effective,
                streak, List.copyOf(months));
    }

    /** Days with a record (any status). */
    public int sessionsRecorded() {
        return present + late + absent + absentCommunicated;
    }

    public int pointsLost() {
        return effectiveAbsences;
    }

    public double pointsKept() {
        return classDays - effectiveAbsences;
    }

    public double percentage() {
        if (classDays == 0) return 100.0;
        return pointsKept() * 100.0 / classDays;
    }

    public ProgressColor color() {
        double percentage = percentage();
        if (percentage >= 85) return ProgressColor.GREEN;
        if (percentage > 60) return ProgressColor.YELLOW;
        return ProgressColor.RED;
    }
}
