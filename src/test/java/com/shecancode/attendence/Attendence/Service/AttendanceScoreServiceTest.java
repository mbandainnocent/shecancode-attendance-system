package com.shecancode.attendence.Attendence.Service;

import com.shecancode.attendence.Attendence.Enum.AttendanceStatus;
import com.shecancode.attendence.Attendence.Repo.AttendanceRepository;
import com.shecancode.attendence.registration.Enum.Status;
import com.shecancode.attendence.registration.Model.Cohort;
import com.shecancode.attendence.registration.Model.CohortGroup;
import com.shecancode.attendence.registration.Model.Program;
import com.shecancode.attendence.registration.Model.Student;
import com.shecancode.attendence.registration.dao.GroupRequest;
import com.shecancode.attendence.registration.service.CohortGroupService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.*;

import static com.shecancode.attendence.Attendence.Enum.AttendanceStatus.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

/** Class days are per group and limited to each student's enrolment. */
@ExtendWith(MockitoExtension.class)
class AttendanceScoreServiceTest {

    // Week 1: Mon 2 - Fri 6 March 2026; week 2: Mon 9 - Fri 13 March.
    private static final LocalDate MON1 = LocalDate.of(2026, 3, 2);
    private static final LocalDate MON2 = LocalDate.of(2026, 3, 9);

    @Mock private AttendanceRepository attendanceRepository;

    private AttendanceScoreService service;
    private Program program;
    private Cohort cohort;
    private CohortGroup groupA;
    private CohortGroup groupB;
    private final List<Object[]> statusRows = new ArrayList<>();
    private final List<Object[]> classDayRows = new ArrayList<>();

    @BeforeEach
    void setUp() {
        service = new AttendanceScoreService(attendanceRepository);
        program = Program.builder().id(UUID.randomUUID()).build();
        cohort = Cohort.builder().id(UUID.randomUUID()).cohortNumber("C1").program(program)
                .startDate(LocalDate.of(2026, 3, 1)).endDate(LocalDate.of(2026, 8, 31)).build();
        CohortGroupService.buildStructure(cohort, true, List.of(
                GroupRequest.builder().name("A").tracks(List.of("Frontend", "Backend")).build(),
                GroupRequest.builder().name("B").tracks(List.of("Backend")).build()));
        cohort.getGroups().forEach(g -> g.setId(UUID.randomUUID()));
        groupA = cohort.getGroups().get(0);
        groupB = cohort.getGroups().get(1);
    }

    private Student student(CohortGroup group) {
        return Student.builder().id(UUID.randomUUID()).status(Status.ACTIVE).cohort(cohort).program(program)
                .group(group).track(group.getTracks().get(0)).enrolledOn(cohort.getStartDate()).build();
    }

    private void record(Student s, LocalDate day, AttendanceStatus status) {
        statusRows.add(new Object[]{s.getId(), day, status});
        classDayRows.add(new Object[]{s.getGroup().getId(), day});
    }

    private Map<UUID, AttendanceScore> scoreAll(Student... students) {
        when(attendanceRepository.findStatusesByCohort(cohort.getId())).thenReturn(statusRows);
        when(attendanceRepository.findClassDaysByCohort(cohort.getId())).thenReturn(classDayRows);
        return service.scoreCohort(cohort.getId(), List.of(students));
    }

    @Test
    void groupAStudentLosesNothingOnGroupBsDays() {
        Student a = student(groupA);
        Student b = student(groupB);
        // Group A meets Monday and Wednesday, group B Tuesday and Thursday.
        record(a, MON1, PRESENT);
        record(a, MON1.plusDays(2), PRESENT);
        record(b, MON1.plusDays(1), PRESENT);
        record(b, MON1.plusDays(3), ABSENT);

        Map<UUID, AttendanceScore> scores = scoreAll(a, b);

        assertEquals(2, scores.get(a.getId()).classDays());
        assertEquals(0, scores.get(a.getId()).effectiveAbsences());
        assertEquals(100.0, scores.get(a.getId()).percentage());
        assertEquals(2, scores.get(b.getId()).classDays());
        assertEquals(1, scores.get(b.getId()).effectiveAbsences());
    }

    @Test
    void aStudentWhoChangedGroupAnswersForEachGroupOnlyWhileInIt() {
        Student a = student(groupA), b = student(groupB), moved = student(groupA);
        for (int d = 0; d < 5; d++) {
            record(a, MON1.plusDays(d), PRESENT);
            record(b, MON1.plusDays(d), PRESENT);
            record(b, MON2.plusDays(d), PRESENT);
        }
        // In group A in week 1 (Friday unmarked), in B from the Monday of week 2 (that Friday unmarked).
        for (int d = 0; d < 4; d++) record(moved, MON1.plusDays(d), PRESENT);
        moved.moveToGroup(groupB, MON2);
        for (int d = 0; d < 4; d++) record(moved, MON2.plusDays(d), PRESENT);

        AttendanceScore score = scoreAll(a, b, moved).get(moved.getId());

        assertEquals(10, score.classDays());
        assertEquals(2, score.unmarked());
    }

    @Test
    void movingBackTheSameDayLeavesNoTrace() {
        Student s = student(groupA);
        s.moveToGroup(groupB, MON2);
        s.moveToGroup(groupA, MON2);
        assertTrue(s.getGroupMoves().isEmpty());
        assertSame(groupA, s.getGroup());
    }

    @Test
    void studentWhoJoinedInWeek2IsNotPenalisedForWeek1() {
        Student early = student(groupA);
        Student late = student(groupA);
        late.setEnrolledOn(MON2);
        for (int d = 0; d < 5; d++) record(early, MON1.plusDays(d), PRESENT);
        for (int d = 0; d < 5; d++) {
            record(early, MON2.plusDays(d), PRESENT);
            record(late, MON2.plusDays(d), PRESENT);
        }

        AttendanceScore score = scoreAll(early, late).get(late.getId());

        assertEquals(5, score.classDays());
        assertEquals(0, score.unmarked());
        assertEquals(0, score.effectiveAbsences());
        assertEquals(100.0, score.percentage());
    }

    @Test
    void droppedStudentIsNotChargedAfterLeaving() {
        Student stayed = student(groupA);
        Student left = student(groupA);
        left.setLeftOn(MON1.plusDays(1));
        for (int d = 0; d < 5; d++) record(stayed, MON1.plusDays(d), PRESENT);
        record(left, MON1, PRESENT);
        record(left, MON1.plusDays(1), PRESENT);

        AttendanceScore score = scoreAll(stayed, left).get(left.getId());

        assertEquals(2, score.classDays());
        assertEquals(0, score.effectiveAbsences());
    }

    @Test
    void unmarkedDayOfOwnGroupIsChargedAsOneAbsence() {
        Student marked = student(groupA);
        Student forgotten = student(groupA);
        record(marked, MON1, PRESENT);
        record(forgotten, MON1, PRESENT);
        record(marked, MON1.plusDays(1), PRESENT); // nobody marked "forgotten" on Tuesday

        AttendanceScore score = scoreAll(marked, forgotten).get(forgotten.getId());

        assertEquals(1, score.unmarked());
        assertEquals(1, score.effectiveAbsences());
        assertEquals(50.0, score.percentage());
    }

    @Test
    void cohortWithoutGroupsWorksAsOneDefaultGroup() {
        Cohort plain = Cohort.builder().id(UUID.randomUUID()).program(program)
                .startDate(LocalDate.of(2026, 3, 1)).endDate(LocalDate.of(2026, 8, 31)).build();
        CohortGroupService.buildStructure(plain, false, null);
        CohortGroup only = plain.getGroups().get(0);
        only.setId(UUID.randomUUID());
        cohort = plain;
        Student s1 = student(only);
        Student s2 = student(only);
        record(s1, MON1, PRESENT);
        record(s2, MON1, LATE_PRESENT);
        record(s1, MON1.plusDays(1), ABSENT_COMMUNICATED);

        Map<UUID, AttendanceScore> scores = scoreAll(s1, s2);

        assertEquals(1, scores.get(s1.getId()).effectiveAbsences());
        assertEquals(1, scores.get(s2.getId()).unmarked());
        assertEquals(1, scores.get(s2.getId()).effectiveAbsences());
    }
}
