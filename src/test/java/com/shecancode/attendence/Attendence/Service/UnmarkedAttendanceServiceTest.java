package com.shecancode.attendence.Attendence.Service;

import com.shecancode.attendence.Attendence.Model.AttendanceSession;
import com.shecancode.attendence.Attendence.Repo.AttendanceRepository;
import com.shecancode.attendence.Attendence.Repo.AttendanceSessionRepository;
import com.shecancode.attendence.Attendence.dao.UnmarkedAttendanceResponse;
import com.shecancode.attendence.registration.Enum.Status;
import com.shecancode.attendence.registration.Model.Cohort;
import com.shecancode.attendence.registration.Model.CohortGroup;
import com.shecancode.attendence.registration.Model.Program;
import com.shecancode.attendence.registration.Model.Student;
import com.shecancode.attendence.registration.Repository.CohortRepository;
import com.shecancode.attendence.registration.Repository.StudentRepository;
import com.shecancode.attendence.registration.dao.GroupRequest;
import com.shecancode.attendence.registration.service.CohortGroupService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.*;
import java.util.*;

import static com.shecancode.attendence.Attendence.Enum.AttendanceStatus.PRESENT;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UnmarkedAttendanceServiceTest {

    private static final LocalDate MON = LocalDate.of(2026, 3, 2);

    @Mock private CohortRepository cohortRepository;
    @Mock private StudentRepository studentRepository;
    @Mock private AttendanceRepository attendanceRepository;
    @Mock private AttendanceSessionRepository sessionRepository;

    @Test
    void unmarkedStudentIsListedWithGroupTrackDateAndTrainerAndIsChargedOneAbsence() {
        Program program = Program.builder().id(UUID.randomUUID()).build();
        Cohort cohort = Cohort.builder().id(UUID.randomUUID()).cohortNumber("C1").program(program)
                .startDate(LocalDate.of(2026, 3, 1)).endDate(LocalDate.of(2026, 8, 31)).build();
        CohortGroupService.buildStructure(cohort, true, List.of(
                GroupRequest.builder().name("A").tracks(List.of("Frontend")).build(),
                GroupRequest.builder().name("B").tracks(List.of("Backend")).build()));
        cohort.getGroups().forEach(g -> { g.setId(UUID.randomUUID()); g.getTracks().forEach(t -> t.setId(UUID.randomUUID())); });
        CohortGroup a = cohort.getGroups().get(0), b = cohort.getGroups().get(1);

        Student marked = student(cohort, a, "Ada");
        Student forgotten = student(cohort, a, "Bea");
        Student inB = student(cohort, b, "Cleo");

        when(cohortRepository.findByIdAndDeletedAtIsNull(cohort.getId())).thenReturn(Optional.of(cohort));
        when(studentRepository.findByCohort_IdAndDeletedAtIsNullOrderByStudentFirstNameAscStudentLastNameAsc(cohort.getId()))
                .thenReturn(List.of(marked, forgotten, inB));
        // Group A met on Monday; only Ada was marked. Group B met on Tuesday; Cleo was marked.
        when(attendanceRepository.findClassDaysByCohort(cohort.getId())).thenReturn(List.of(
                new Object[]{a.getId(), MON}, new Object[]{b.getId(), MON.plusDays(1)}));
        when(attendanceRepository.findStatusesByCohort(cohort.getId())).thenReturn(List.of(
                new Object[]{marked.getId(), MON, PRESENT}, new Object[]{inB.getId(), MON.plusDays(1), PRESENT}));
        when(sessionRepository.findByGroupIdInAndSessionDateBetween(any(), any(), any())).thenReturn(List.of(
                AttendanceSession.builder().group(a).sessionDate(MON).takenByName("Trainer T").build()));

        UnmarkedAttendanceService service = new UnmarkedAttendanceService(cohortRepository, studentRepository,
                attendanceRepository, sessionRepository, Clock.fixed(Instant.parse("2026-03-20T08:00:00Z"), ZoneOffset.UTC));
        UnmarkedAttendanceResponse response = service.findUnmarked(program.getId(), cohort.getId(), null, null);

        assertEquals(YearMonth.of(2026, 3), response.month());
        assertEquals(1, response.total());
        UnmarkedAttendanceResponse.UnmarkedDay day = response.unmarked().get(0);
        assertEquals(forgotten.getId(), day.studentId());
        assertEquals("A", day.groupName());
        assertEquals("Frontend", day.trackName());
        assertEquals(MON, day.date());
        assertEquals("Trainer T", day.trainerName());

        // ...and the same day is one absence in her score.
        AttendanceScore score = AttendanceScoreService.score(forgotten, List.of(MON), Map.of());
        assertEquals(1, score.effectiveAbsences());
    }

    private static Student student(Cohort cohort, CohortGroup group, String name) {
        return Student.builder().id(UUID.randomUUID()).studentFirstName(name).studentLastName("X")
                .status(Status.ACTIVE).cohort(cohort).program(cohort.getProgram())
                .group(group).track(group.getTracks().get(0)).enrolledOn(cohort.getStartDate()).build();
    }
}
