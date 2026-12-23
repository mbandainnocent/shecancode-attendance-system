package com.shecancode.attendence.Attendence.Service;

import com.shecancode.attendence.Attendence.Enum.AttendanceStatus;
import com.shecancode.attendence.Attendence.Enum.ProgressColor;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;

import static com.shecancode.attendence.Attendence.Enum.AttendanceStatus.*;
import static org.junit.jupiter.api.Assertions.*;

class AttendanceScoreTest {

    private static final LocalDate MARCH_2 = LocalDate.of(2026, 3, 2);

    /** Consecutive class days from 2 March with the given statuses (null = unmarked). */
    private static AttendanceScore scoreOf(AttendanceStatus... statuses) {
        List<LocalDate> days = new ArrayList<>();
        Map<LocalDate, AttendanceStatus> records = new HashMap<>();
        for (int i = 0; i < statuses.length; i++) {
            LocalDate day = MARCH_2.plusDays(i);
            days.add(day);
            if (statuses[i] != null) records.put(day, statuses[i]);
        }
        return AttendanceScore.of(days, records);
    }

    @Test
    void givenNoClassDays_whenScored_thenFullMarksAndGreen() {
        AttendanceScore score = AttendanceScore.empty();

        assertEquals(100.0, score.percentage());
        assertEquals(ProgressColor.GREEN, score.color());
        assertEquals(0, score.consecutiveAbsences());
    }

    @Test
    void givenAbsenceWithNotice_whenScored_thenSameAsAbsence() {
        AttendanceScore withNotice = scoreOf(PRESENT, ABSENT_COMMUNICATED, PRESENT, PRESENT);
        AttendanceScore without = scoreOf(PRESENT, ABSENT, PRESENT, PRESENT);

        assertEquals(1, withNotice.effectiveAbsences());
        assertEquals(without.effectiveAbsences(), withNotice.effectiveAbsences());
        assertEquals(75.0, withNotice.percentage());
        assertEquals(without.percentage(), withNotice.percentage());
    }

    @Test
    void givenTwoLates_whenScored_thenNothingLost() {
        AttendanceScore score = scoreOf(LATE_PRESENT, LATE_PRESENT, PRESENT);

        assertEquals(0, score.effectiveAbsences());
        assertEquals(100.0, score.percentage());
    }

    @Test
    void givenThreeLates_whenScored_thenOneAbsence() {
        AttendanceScore score = scoreOf(LATE_PRESENT, LATE_PRESENT, LATE_PRESENT, PRESENT);

        assertEquals(1, score.effectiveAbsences());
        assertEquals(75.0, score.percentage());
    }

    @Test
    void givenFiveAndSixLates_whenScored_thenOneAndTwoAbsences() {
        assertEquals(1, scoreOf(LATE_PRESENT, LATE_PRESENT, LATE_PRESENT, LATE_PRESENT, LATE_PRESENT).effectiveAbsences());
        assertEquals(2, scoreOf(LATE_PRESENT, LATE_PRESENT, LATE_PRESENT, LATE_PRESENT, LATE_PRESENT, LATE_PRESENT)
                .effectiveAbsences());
    }

    @Test
    void givenUnmarkedClassDay_whenScored_thenCountsAsAbsence() {
        AttendanceScore score = scoreOf(PRESENT, null, PRESENT, PRESENT);

        assertEquals(1, score.unmarked());
        assertEquals(1, score.effectiveAbsences());
        assertEquals(75.0, score.percentage());
        assertEquals(3, score.sessionsRecorded());
        assertEquals(4, score.classDays());
    }

    @Test
    void givenLatesInTwoMonths_whenScored_thenLatesResetEachMonth() {
        LocalDate mar30 = LocalDate.of(2026, 3, 30), mar31 = LocalDate.of(2026, 3, 31), apr1 = LocalDate.of(2026, 4, 1);
        AttendanceScore score = AttendanceScore.of(List.of(mar30, mar31, apr1),
                Map.of(mar30, LATE_PRESENT, mar31, LATE_PRESENT, apr1, LATE_PRESENT));

        // 2 lates in March + 1 in April: no month reaches 3.
        assertEquals(0, score.effectiveAbsences());
        assertEquals(List.of(YearMonth.of(2026, 3), YearMonth.of(2026, 4)),
                score.months().stream().map(AttendanceScore.MonthScore::month).toList());
    }

    @Test
    void givenRecentAbsencesOfAllKinds_whenScored_thenStreakCountsThemAll() {
        // oldest first: ABSENT, PRESENT, ABSENT, unmarked, ABSENT_COMMUNICATED
        AttendanceScore score = scoreOf(ABSENT, PRESENT, ABSENT, null, ABSENT_COMMUNICATED);

        assertEquals(3, score.consecutiveAbsences());
        assertEquals(4, score.effectiveAbsences());
    }

    @Test
    void givenMostRecentDayAttended_whenScored_thenStreakIsZero() {
        AttendanceScore score = scoreOf(ABSENT, ABSENT, ABSENT, LATE_PRESENT);

        assertEquals(0, score.consecutiveAbsences());
    }

    @Test
    void givenPercentages_whenColored_thenThresholdsApply() {
        // 17/20 = 85% -> GREEN, 16/20 = 80% -> YELLOW, 12/20 = 60% -> RED (yellow needs more than 60%)
        assertEquals(ProgressColor.GREEN, scoreWithAbsences(20, 3).color());
        assertEquals(ProgressColor.YELLOW, scoreWithAbsences(20, 4).color());
        assertEquals(ProgressColor.RED, scoreWithAbsences(20, 8).color());
    }

    private static AttendanceScore scoreWithAbsences(int days, int absences) {
        AttendanceStatus[] statuses = new AttendanceStatus[days];
        Arrays.fill(statuses, PRESENT);
        for (int i = 0; i < absences; i++) statuses[i] = ABSENT;
        return scoreOf(statuses);
    }
}
