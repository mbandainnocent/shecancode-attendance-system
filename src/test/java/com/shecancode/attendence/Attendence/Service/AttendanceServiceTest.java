package com.shecancode.attendence.Attendence.Service;

import com.shecancode.attendence.Attendence.Enum.AttendanceStatus;
import com.shecancode.attendence.Attendence.Event.OutboxEvent;
import com.shecancode.attendence.Attendence.Event.OutboxEventFactory;
import com.shecancode.attendence.Attendence.Event.OutboxRepository;
import com.shecancode.attendence.Attendence.Exception.AttendanceEditLockedException;
import com.shecancode.attendence.Attendence.Model.Attendance;
import com.shecancode.attendence.Attendence.Model.AttendanceSession;
import com.shecancode.attendence.Attendence.Repo.AttendanceAlertRepository;
import com.shecancode.attendence.Attendence.Repo.AttendanceRepository;
import com.shecancode.attendence.Attendence.Repo.AttendanceSessionRepository;
import com.shecancode.attendence.registration.Repository.ProgramRepository;
import com.shecancode.attendence.Attendence.dao.AttendanceEntryRequest;
import com.shecancode.attendence.Attendence.dao.AttendanceReportResponse;
import com.shecancode.attendence.Attendence.dao.AttendanceRegisterRequest;
import com.shecancode.attendence.Attendence.dao.AttendanceRegisterResponse;
import com.shecancode.attendence.Attendence.dao.SkippedStudent;
import com.shecancode.attendence.Attendence.dao.StudentAttendanceRequestDto;
import com.shecancode.attendence.Attendence.dao.StudentAttendanceSaveResponse;
import com.shecancode.attendence.auth.model.AppUser;
import com.shecancode.attendence.auth.model.Role;
import com.shecancode.attendence.registration.Enum.LifecycleStatus;
import com.shecancode.attendence.registration.Enum.Status;
import com.shecancode.attendence.registration.Exception.CohortProgramMismatchException;
import com.shecancode.attendence.registration.Exception.ReadOnlyException;
import com.shecancode.attendence.registration.Exception.ResourceNotFoundException;
import com.shecancode.attendence.registration.Exception.StudentDroppedOutException;
import com.shecancode.attendence.registration.Model.Cohort;
import com.shecancode.attendence.registration.Model.CohortGroup;
import com.shecancode.attendence.registration.dao.GroupRequest;
import com.shecancode.attendence.registration.service.CohortGroupService;
import com.shecancode.attendence.registration.Model.Program;
import com.shecancode.attendence.registration.Model.Student;
import com.shecancode.attendence.registration.Repository.CohortRepository;
import com.shecancode.attendence.registration.Repository.StudentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.*;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AttendanceServiceTest {

    private static final ZoneId KIGALI = ZoneId.of("Africa/Kigali");
    private static final LocalDate TODAY = LocalDate.of(2026, 3, 10);

    @Mock private AttendanceRepository attendanceRepository;
    @Mock private AttendanceSessionRepository sessionRepository;
    @Mock private AttendanceAlertRepository alertRepository;
    @Mock private ProgramRepository programRepository;
    @Mock private StudentRepository studentRepository;
    @Mock private CohortRepository cohortRepository;
    @Mock private ParticipantService participantService;
    @Mock private AttendanceScoreService scoreService;
    @Mock private AttendanceAlertService alertService;
    @Mock private OutboxRepository outboxRepository;
    @Mock private com.shecancode.attendence.auth.repository.UserRepository userRepository;
    @Mock private OutboxEventFactory outboxEventFactory;

    private AttendanceService service;

    private Program program;
    private Cohort cohort;
    private CohortGroup group;
    private AppUser trainer;
    private AppUser admin;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(TODAY.atTime(10, 0).atZone(KIGALI).toInstant(), KIGALI);
        service = new AttendanceService(attendanceRepository, sessionRepository, alertRepository, programRepository,
                studentRepository, cohortRepository, participantService, scoreService, alertService, outboxRepository,
                outboxEventFactory, userRepository, clock);

        program = Program.builder().id(UUID.randomUUID()).programName("Backend").build();
        cohort = Cohort.builder().id(UUID.randomUUID()).cohortNumber("C1").program(program)
                .startDate(LocalDate.of(2026, 3, 1)).endDate(LocalDate.of(2026, 9, 1)).build();
        CohortGroupService.buildStructure(cohort, false, null);
        group = cohort.getGroups().get(0);
        group.setId(UUID.randomUUID());
        group.getTracks().get(0).setId(UUID.randomUUID());
        trainer = AppUser.builder().id(UUID.randomUUID()).username("t@x.org").fullName("Trainer T").role(Role.TRAINER).build();
        admin = AppUser.builder().id(UUID.randomUUID()).username("a@x.org").fullName("Admin A").role(Role.ADMIN).build();

        lenient().when(cohortRepository.findByIdAndDeletedAtIsNull(cohort.getId())).thenReturn(Optional.of(cohort));
        lenient().when(sessionRepository.saveAndFlush(any())).thenAnswer(inv -> {
            AttendanceSession s = inv.getArgument(0);
            s.setId(UUID.randomUUID());
            s.setVersion(0L); // as Hibernate does on insert
            return s;
        });
        lenient().when(outboxEventFactory.createAttendanceOutboxEvent(any())).thenReturn(new OutboxEvent());
        lenient().when(outboxEventFactory.createAttendanceUpdatedEvent(any())).thenReturn(new OutboxEvent());
        lenient().when(participantService.updateProgress(any(), any())).thenReturn(AttendanceScore.empty());
    }

    private Student student(Status status, Cohort studentCohort) {
        CohortGroup studentGroup = studentCohort.getGroups().isEmpty() ? null : studentCohort.getGroups().get(0);
        return Student.builder().id(UUID.randomUUID()).studentFirstName("Ada").studentLastName("L")
                .email(UUID.randomUUID() + "@x.org").status(status)
                .cohort(studentCohort).program(studentCohort.getProgram())
                .group(studentGroup).track(studentGroup == null ? null : studentGroup.getTracks().get(0)).build();
    }

    private void lookupById(Student s) {
        when(studentRepository.findByIdAndDeletedAtIsNull(s.getId())).thenReturn(Optional.of(s));
    }

    private AttendanceSession existingSession(LocalDate date) {
        AttendanceSession session = AttendanceSession.builder().id(UUID.randomUUID()).cohort(cohort).program(program)
                .group(group).sessionDate(date).takenByName("Trainer T").version(0L).build();
        when(sessionRepository.findByGroupIdAndSessionDate(group.getId(), date)).thenReturn(Optional.of(session));
        return session;
    }

    private static StudentAttendanceRequestDto entry(Student s, AttendanceStatus status) {
        return StudentAttendanceRequestDto.builder().studentId(s.getId()).attendanceStatus(status)
                .checkInTime(status.allowsCheckInTime() ? LocalTime.of(9, 0) : null).build();
    }

    private static AttendanceRegisterRequest register(StudentAttendanceRequestDto... entries) {
        return new AttendanceRegisterRequest(List.of(entries));
    }

    @Test
    void givenTrainer_whenSavingYesterday_thenLocked() {
        Student s = student(Status.ACTIVE, cohort);

        assertThrows(AttendanceEditLockedException.class, () -> service.saveRegister(
                program.getId(), cohort.getId(), null, TODAY.minusDays(1), register(entry(s, AttendanceStatus.PRESENT)), trainer));
        verifyNoInteractions(attendanceRepository);
    }

    @Test
    void givenAdmin_whenSavingYesterday_thenSaved() {
        Student s = student(Status.ACTIVE, cohort);
        when(sessionRepository.findByGroupIdAndSessionDate(group.getId(), TODAY.minusDays(1))).thenReturn(Optional.empty());
        when(studentRepository.findAllById(anyList())).thenReturn(List.of(s));

        AttendanceRegisterResponse response = service.saveRegister(
                program.getId(), cohort.getId(), null, TODAY.minusDays(1), register(entry(s, AttendanceStatus.PRESENT)), admin);

        assertEquals(1, response.getRecords().size());
        assertEquals("Admin A", response.getTakenByName());
    }

    @Test
    void givenFutureDate_whenSaving_thenRejected() {
        Student s = student(Status.ACTIVE, cohort);

        assertThrows(IllegalArgumentException.class, () -> service.saveRegister(
                program.getId(), cohort.getId(), null, TODAY.plusDays(1), register(entry(s, AttendanceStatus.PRESENT)), admin));
    }

    @Test
    void givenCohortFromAnotherProgram_whenSaving_thenMismatch() {
        Student s = student(Status.ACTIVE, cohort);

        assertThrows(CohortProgramMismatchException.class, () -> service.saveRegister(
                UUID.randomUUID(), cohort.getId(), null, TODAY, register(entry(s, AttendanceStatus.PRESENT)), trainer));
    }

    @Test
    void givenPresentWithoutCheckInTime_whenSaving_thenSavedWithoutATime() {
        Student s = student(Status.ACTIVE, cohort);
        StudentAttendanceRequestDto dto = StudentAttendanceRequestDto.builder()
                .studentId(s.getId()).attendanceStatus(AttendanceStatus.PRESENT).build();
        when(sessionRepository.findByGroupIdAndSessionDate(group.getId(), TODAY)).thenReturn(Optional.empty());
        when(studentRepository.findAllById(anyList())).thenReturn(List.of(s));

        AttendanceRegisterResponse response = service.saveRegister(
                program.getId(), cohort.getId(), null, TODAY, register(dto), trainer);

        assertEquals(1, response.getRecords().size());
        assertEquals("PRESENT", response.getRecords().get(0).getAttendanceStatus());
        assertNull(response.getRecords().get(0).getCheckInTime());
    }

    @Test
    void givenCheckInTimeLaterToday_whenSaving_thenRejectedAsAFieldError() {
        Student s = student(Status.ACTIVE, cohort);
        StudentAttendanceRequestDto dto = StudentAttendanceRequestDto.builder()
                .studentId(s.getId()).attendanceStatus(AttendanceStatus.PRESENT).checkInTime(LocalTime.of(11, 0)).build();

        var error = assertThrows(com.shecancode.attendence.registration.Exception.FieldValidationException.class,
                () -> service.saveRegister(program.getId(), cohort.getId(), null, TODAY, register(dto), trainer));
        assertEquals("students[0].checkInTime", error.getFieldErrors().get(0).field());
    }

    @Test
    void givenAStaleRevision_whenSaving_thenRefusedWithoutWriting() {
        Student s = student(Status.ACTIVE, cohort);
        AttendanceSession session = existingSession(TODAY);
        session.setVersion(2L); // revision 3

        var error = assertThrows(com.shecancode.attendence.Attendence.Exception.RegisterChangedException.class,
                () -> service.saveRegister(program.getId(), cohort.getId(), null, TODAY,
                        register(entry(s, AttendanceStatus.ABSENT)), admin, 2L));

        assertEquals(3L, error.getCurrentRevision());
        verify(attendanceRepository, never()).saveAllAndFlush(any());
    }

    @Test
    void givenTheCurrentRevision_whenSaving_thenSaved() {
        Student s = student(Status.ACTIVE, cohort);
        AttendanceSession session = existingSession(TODAY);
        session.setVersion(2L);
        when(attendanceRepository.findBySessionId(session.getId())).thenReturn(List.of());
        when(studentRepository.findAllById(anyList())).thenReturn(List.of(s));

        AttendanceRegisterResponse response = service.saveRegister(program.getId(), cohort.getId(), null, TODAY,
                register(entry(s, AttendanceStatus.ABSENT)), admin, 3L);

        assertEquals(1, response.getRecords().size());
    }

    @Test
    void givenNoRegisterYet_thenRevisionZeroIsCurrent() {
        Student s = student(Status.ACTIVE, cohort);
        when(sessionRepository.findByGroupIdAndSessionDate(group.getId(), TODAY)).thenReturn(Optional.empty());
        when(studentRepository.findAllById(anyList())).thenReturn(List.of(s));
        AttendanceRegisterRequest request = register(entry(s, AttendanceStatus.ABSENT));
        request.setExpectedRevision(0L);
        doAnswer(inv -> {
            AttendanceSession saved = inv.getArgument(0);
            // A preset @Version makes Spring Data merge instead of insert (breaking the new register).
            assertNull(saved.getVersion(), "a new register must reach the repository without a version");
            saved.setId(UUID.randomUUID());
            saved.setVersion(0L);
            return saved;
        }).when(sessionRepository).saveAndFlush(any());

        AttendanceRegisterResponse response = service.saveRegister(program.getId(), cohort.getId(), null, TODAY,
                request, trainer);

        assertEquals(1L, response.getRevision());
    }

    @Test
    void givenSameStudentTwice_whenSaving_thenRejected() {
        Student s = student(Status.ACTIVE, cohort);

        assertThrows(IllegalArgumentException.class, () -> service.saveRegister(program.getId(), cohort.getId(), null, TODAY,
                register(entry(s, AttendanceStatus.PRESENT), entry(s, AttendanceStatus.ABSENT)), trainer));
    }

    @Test
    void givenMixedStudents_whenSaving_thenInvalidOnesSkippedAndValidOneSavedAndScored() {
        Student active = student(Status.ACTIVE, cohort);
        Student dropped = student(Status.DROPPED_OUT, cohort);
        Cohort otherCohort = Cohort.builder().id(UUID.randomUUID()).program(program).build();
        Student elsewhere = student(Status.ACTIVE, otherCohort);
        UUID unknownId = UUID.randomUUID();
        StudentAttendanceRequestDto unknown = StudentAttendanceRequestDto.builder()
                .studentId(unknownId).attendanceStatus(AttendanceStatus.ABSENT).build();

        when(sessionRepository.findByGroupIdAndSessionDate(group.getId(), TODAY)).thenReturn(Optional.empty());
        when(studentRepository.findAllById(anyList())).thenReturn(List.of(active, dropped, elsewhere));

        AttendanceRegisterResponse response = service.saveRegister(program.getId(), cohort.getId(), null, TODAY,
                register(entry(active, AttendanceStatus.ABSENT), entry(dropped, AttendanceStatus.PRESENT),
                        entry(elsewhere, AttendanceStatus.PRESENT), unknown), trainer);

        assertEquals(1, response.getRecords().size());
        assertNull(response.getRecords().get(0).getCheckInTime());
        assertEquals(trainer.getId(), response.getRecords().get(0).getRecordedById());
        assertEquals(List.of(
                new SkippedStudent(dropped.getId(), SkippedStudent.Reason.DROPPED_OUT),
                new SkippedStudent(elsewhere.getId(), SkippedStudent.Reason.NOT_IN_COHORT),
                new SkippedStudent(unknownId, SkippedStudent.Reason.NOT_FOUND)), response.getSkipped());
        verify(participantService).updateProgress(active, program);
        verify(alertService).evaluate(eq(active), any(), any(), eq(trainer));
    }

    @Test
    void givenUnchangedResubmission_whenSaving_thenNoEventsAndNoRescore() {
        Student s = student(Status.ACTIVE, cohort);
        AttendanceSession session = AttendanceSession.builder().id(UUID.randomUUID()).cohort(cohort).program(program)
                .sessionDate(TODAY).takenByName("Trainer T").build();
        Attendance existing = Attendance.builder().attendanceId(UUID.randomUUID()).session(session).student(s)
                .program(program).cohort(cohort).attendanceRecordedDate(TODAY)
                .attendanceStatus(AttendanceStatus.PRESENT).checkInTime(LocalTime.of(9, 0)).build();

        when(sessionRepository.findByGroupIdAndSessionDate(group.getId(), TODAY)).thenReturn(Optional.of(session));
        when(attendanceRepository.findBySessionId(session.getId())).thenReturn(List.of(existing));
        when(studentRepository.findAllById(anyList())).thenReturn(List.of(s));

        service.saveRegister(program.getId(), cohort.getId(), null, TODAY, register(entry(s, AttendanceStatus.PRESENT)), trainer);

        verify(outboxRepository).saveAll(List.of());
        assertEquals(1, existing.getRevision());
        verifyNoInteractions(participantService, alertService);
        verify(sessionRepository, never()).saveAndFlush(any());
    }

    @Test
    void givenRemarksOnlyChange_whenSaving_thenUpdatedEventButNoRescore() {
        Student s = student(Status.ACTIVE, cohort);
        AttendanceSession session = AttendanceSession.builder().id(UUID.randomUUID()).cohort(cohort).program(program)
                .sessionDate(TODAY).build();
        Attendance existing = Attendance.builder().attendanceId(UUID.randomUUID()).session(session).student(s)
                .program(program).cohort(cohort).attendanceRecordedDate(TODAY)
                .attendanceStatus(AttendanceStatus.PRESENT).checkInTime(LocalTime.of(9, 0)).build();
        StudentAttendanceRequestDto dto = entry(s, AttendanceStatus.PRESENT);
        dto.setRemarks("Left early");

        when(sessionRepository.findByGroupIdAndSessionDate(group.getId(), TODAY)).thenReturn(Optional.of(session));
        when(attendanceRepository.findBySessionId(session.getId())).thenReturn(List.of(existing));
        when(studentRepository.findAllById(anyList())).thenReturn(List.of(s));

        service.saveRegister(program.getId(), cohort.getId(), null, TODAY, register(dto), trainer);

        assertEquals("Left early", existing.getRemarks());
        // A change raises the revision, which the stipend service uses to tell new from stale events.
        assertEquals(2, existing.getRevision());
        verify(outboxEventFactory).createAttendanceUpdatedEvent(existing);
        verifyNoInteractions(participantService, alertService);
    }

    @Test
    void givenSingleStudentWithoutStatus_whenSaving_thenRejected() {
        assertThrows(IllegalArgumentException.class, () -> service.saveStudentAttendance(program.getId(), cohort.getId(),
                TODAY, UUID.randomUUID(), new AttendanceEntryRequest(), trainer));
    }

    @Test
    void givenDroppedOutStudent_whenSavingSingle_thenConflictInsteadOfSkip() {
        Student dropped = student(Status.DROPPED_OUT, cohort);
        lookupById(dropped);
        when(sessionRepository.findByGroupIdAndSessionDate(group.getId(), TODAY)).thenReturn(Optional.empty());
        when(studentRepository.findAllById(anyList())).thenReturn(List.of(dropped));

        assertThrows(StudentDroppedOutException.class, () -> service.saveStudentAttendance(program.getId(), cohort.getId(),
                TODAY, dropped.getId(), AttendanceEntryRequest.builder().attendanceStatus(AttendanceStatus.ABSENT).build(), trainer));
    }

    @Test
    void givenSingleStudent_whenSaving_thenRecordReturned() {
        Student s = student(Status.ACTIVE, cohort);
        lookupById(s);
        when(sessionRepository.findByGroupIdAndSessionDate(group.getId(), TODAY)).thenReturn(Optional.empty());
        when(studentRepository.findAllById(anyList())).thenReturn(List.of(s));

        StudentAttendanceSaveResponse response = service.saveStudentAttendance(program.getId(), cohort.getId(), TODAY,
                s.getId(), AttendanceEntryRequest.builder().attendanceStatus(AttendanceStatus.LATE_PRESENT)
                        .checkInTime(LocalTime.of(9, 20)).build(), trainer);

        assertEquals("LATE_PRESENT", response.getRecord().getAttendanceStatus());
        assertEquals(s.getId(), response.getRecord().getStudentId());
    }

    @Test
    void givenPartialUpdate_whenUpdatingById_thenOnlySentFieldsChangeAndStudentRescored() {
        Student s = student(Status.ACTIVE, cohort);
        AttendanceSession session = AttendanceSession.builder().id(UUID.randomUUID()).cohort(cohort).program(program)
                .sessionDate(TODAY).build();
        Attendance existing = Attendance.builder().attendanceId(UUID.randomUUID()).session(session).student(s)
                .program(program).cohort(cohort).attendanceRecordedDate(TODAY)
                .attendanceStatus(AttendanceStatus.PRESENT).checkInTime(LocalTime.of(9, 0)).remarks("On time").build();
        when(attendanceRepository.findById(existing.getAttendanceId())).thenReturn(Optional.of(existing));
        when(sessionRepository.findByGroupIdAndSessionDate(group.getId(), TODAY)).thenReturn(Optional.of(session));
        when(attendanceRepository.findBySessionId(session.getId())).thenReturn(List.of(existing));
        when(studentRepository.findAllById(anyList())).thenReturn(List.of(s));

        service.updateAttendance(existing.getAttendanceId(),
                AttendanceEntryRequest.builder().attendanceStatus(AttendanceStatus.LATE_PRESENT).build(), trainer);

        assertEquals(AttendanceStatus.LATE_PRESENT, existing.getAttendanceStatus());
        assertEquals(LocalTime.of(9, 0), existing.getCheckInTime());
        assertEquals("On time", existing.getRemarks());
        verify(participantService).updateProgress(s, program);
    }

    @Test
    void givenAbsentRecordWithNoCheckIn_whenUpdatingRemarksOnly_thenSaved() {
        Student s = student(Status.ACTIVE, cohort);
        AttendanceSession session = AttendanceSession.builder().id(UUID.randomUUID()).cohort(cohort).program(program)
                .sessionDate(TODAY).build();
        Attendance existing = Attendance.builder().attendanceId(UUID.randomUUID()).session(session).student(s)
                .program(program).cohort(cohort).attendanceRecordedDate(TODAY)
                .attendanceStatus(AttendanceStatus.ABSENT).build();
        when(attendanceRepository.findById(existing.getAttendanceId())).thenReturn(Optional.of(existing));
        when(sessionRepository.findByGroupIdAndSessionDate(group.getId(), TODAY)).thenReturn(Optional.of(session));
        when(attendanceRepository.findBySessionId(session.getId())).thenReturn(List.of(existing));
        when(studentRepository.findAllById(anyList())).thenReturn(List.of(s));

        service.updateAttendance(existing.getAttendanceId(), AttendanceEntryRequest.builder().remarks("Sick").build(), trainer);

        assertEquals("Sick", existing.getRemarks());
        assertEquals(AttendanceStatus.ABSENT, existing.getAttendanceStatus());
        verifyNoInteractions(participantService);
    }

    @Test
    void givenYesterdaysRecord_whenTrainerUpdatesById_thenLocked() {
        Student s = student(Status.ACTIVE, cohort);
        Attendance existing = Attendance.builder().attendanceId(UUID.randomUUID()).student(s).program(program)
                .cohort(cohort).attendanceRecordedDate(TODAY.minusDays(1)).attendanceStatus(AttendanceStatus.ABSENT).build();
        when(attendanceRepository.findById(existing.getAttendanceId())).thenReturn(Optional.of(existing));

        assertThrows(AttendanceEditLockedException.class, () -> service.updateAttendance(existing.getAttendanceId(),
                AttendanceEntryRequest.builder().attendanceStatus(AttendanceStatus.PRESENT).checkInTime(LocalTime.of(9, 0)).build(),
                trainer));
    }

    @Test
    void givenUnknownId_whenUpdating_thenNotFound() {
        when(attendanceRepository.findById(any())).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> service.updateAttendance(UUID.randomUUID(),
                new AttendanceEntryRequest(), admin));
    }

    @Test
    void givenClosedCohort_whenSavingRegister_thenReadOnly() {
        cohort.setStatus(LifecycleStatus.CLOSED);
        Student s = student(Status.ACTIVE, cohort);

        assertThrows(ReadOnlyException.class, () -> service.saveRegister(program.getId(), cohort.getId(), null, TODAY,
                register(entry(s, AttendanceStatus.PRESENT)), admin));
        verifyNoInteractions(attendanceRepository);
    }

    @Test
    void givenClosedProgram_whenUpdatingById_thenReadOnly() {
        program.setStatus(LifecycleStatus.CLOSED);
        Student s = student(Status.ACTIVE, cohort);
        Attendance existing = Attendance.builder().attendanceId(UUID.randomUUID()).student(s).program(program)
                .cohort(cohort).attendanceRecordedDate(TODAY).attendanceStatus(AttendanceStatus.ABSENT).build();
        when(attendanceRepository.findById(existing.getAttendanceId())).thenReturn(Optional.of(existing));

        assertThrows(ReadOnlyException.class, () -> service.updateAttendance(existing.getAttendanceId(),
                AttendanceEntryRequest.builder().remarks("x").build(), admin));
    }

    @Test
    void givenInactiveAndGraduatedStudents_whenSaving_thenSkipped() {
        Student inactive = student(Status.INACTIVE, cohort);
        Student graduated = student(Status.GRADUATED, cohort);
        when(sessionRepository.findByGroupIdAndSessionDate(group.getId(), TODAY)).thenReturn(Optional.empty());
        when(studentRepository.findAllById(anyList())).thenReturn(List.of(inactive, graduated));

        AttendanceRegisterResponse response = service.saveRegister(program.getId(), cohort.getId(), null, TODAY,
                register(entry(inactive, AttendanceStatus.PRESENT), entry(graduated, AttendanceStatus.PRESENT)), admin);

        assertEquals(List.of(
                new SkippedStudent(inactive.getId(), SkippedStudent.Reason.INACTIVE),
                new SkippedStudent(graduated.getId(), SkippedStudent.Reason.GRADUATED)), response.getSkipped());
    }

    @Test
    void givenReportRange_whenFromAfterTo_thenRejected() {
        assertThrows(IllegalArgumentException.class, () -> service.getCohortAttendance(program.getId(), cohort.getId(),
                TODAY, TODAY.minusDays(1), null, null));
    }

    @Test
    void givenReportRange_whenLongerThanAYear_thenRejected() {
        assertThrows(IllegalArgumentException.class, () -> service.getCohortAttendance(program.getId(), cohort.getId(),
                TODAY.minusDays(400), TODAY, null, null));
    }

    @Test
    void givenRecords_whenReporting_thenTotalsAndDefaultRange() {
        Student s = student(Status.ACTIVE, cohort);
        AttendanceSession session = AttendanceSession.builder().id(UUID.randomUUID()).build();
        List<Attendance> rows = List.of(
                row(s, session, AttendanceStatus.PRESENT), row(s, session, AttendanceStatus.LATE_PRESENT),
                row(s, session, AttendanceStatus.ABSENT), row(s, session, AttendanceStatus.ABSENT_COMMUNICATED));
        when(attendanceRepository.findAll(any(org.springframework.data.jpa.domain.Specification.class),
                any(org.springframework.data.domain.Sort.class))).thenReturn(rows);

        AttendanceReportResponse report = service.getCohortAttendance(program.getId(), cohort.getId(), null, null, null, null);

        assertEquals(TODAY, report.getTo());
        assertEquals(TODAY.minusDays(29), report.getFrom());
        assertEquals(new AttendanceReportResponse.Totals(4, 1, 1, 1, 1, 50.0, 50.0), report.getTotals());
        assertEquals(4, report.getRecords().size());
    }

    @Test
    void givenTrainerAndGroupMetYesterday_whenFillingInUnmarkedStudent_thenSaved() {
        Student marked = student(Status.ACTIVE, cohort);
        Student unmarked = student(Status.ACTIVE, cohort);
        AttendanceSession session = existingSession(TODAY.minusDays(1));
        Attendance existing = Attendance.builder().attendanceId(UUID.randomUUID()).session(session).student(marked)
                .program(program).cohort(cohort).group(group).attendanceRecordedDate(TODAY.minusDays(1))
                .attendanceStatus(AttendanceStatus.PRESENT).checkInTime(LocalTime.of(9, 0)).build();
        when(attendanceRepository.findBySessionId(session.getId())).thenReturn(List.of(existing));
        when(studentRepository.findAllById(anyList())).thenReturn(List.of(marked, unmarked));

        // The trainer resends the whole register: the existing record is unchanged, the missing one is added.
        AttendanceRegisterResponse response = service.saveRegister(program.getId(), cohort.getId(), null, TODAY.minusDays(1),
                register(entry(marked, AttendanceStatus.PRESENT), entry(unmarked, AttendanceStatus.LATE_PRESENT)), trainer);

        assertEquals(2, response.getRecords().size());
        verify(participantService).updateProgress(unmarked, program);
        verify(participantService, never()).updateProgress(marked, program);
    }

    @Test
    void givenTrainerAndGroupMetYesterday_whenChangingAnExistingRecord_thenLocked() {
        Student s = student(Status.ACTIVE, cohort);
        AttendanceSession session = existingSession(TODAY.minusDays(1));
        Attendance existing = Attendance.builder().attendanceId(UUID.randomUUID()).session(session).student(s)
                .program(program).cohort(cohort).group(group).attendanceRecordedDate(TODAY.minusDays(1))
                .attendanceStatus(AttendanceStatus.ABSENT).build();
        when(attendanceRepository.findBySessionId(session.getId())).thenReturn(List.of(existing));
        when(studentRepository.findAllById(anyList())).thenReturn(List.of(s));

        assertThrows(AttendanceEditLockedException.class, () -> service.saveRegister(program.getId(), cohort.getId(), null,
                TODAY.minusDays(1), register(entry(s, AttendanceStatus.PRESENT)), trainer));
        assertEquals(AttendanceStatus.ABSENT, existing.getAttendanceStatus());
    }

    @Test
    void givenTrainer_whenFillingInBeforeLastMonth_thenLocked() {
        Student s = student(Status.ACTIVE, cohort);
        cohort.setStartDate(LocalDate.of(2026, 1, 1));
        LocalDate january = LocalDate.of(2026, 1, 20);
        existingSession(january);

        assertThrows(AttendanceEditLockedException.class, () -> service.saveRegister(program.getId(), cohort.getId(), null,
                january, register(entry(s, AttendanceStatus.PRESENT)), trainer));
    }

    @Test
    void givenCohortWithGroups_whenStudentOfOtherGroupIsSent_thenSkippedNotInGroup() {
        Cohort grouped = Cohort.builder().id(UUID.randomUUID()).cohortNumber("C2").program(program)
                .startDate(LocalDate.of(2026, 3, 1)).endDate(LocalDate.of(2026, 9, 1)).build();
        CohortGroupService.buildStructure(grouped, true, List.of(
                GroupRequest.builder().name("A").tracks(List.of("Frontend", "Backend")).build(),
                GroupRequest.builder().name("B").tracks(List.of("Backend")).build()));
        grouped.getGroups().forEach(g -> { g.setId(UUID.randomUUID()); g.getTracks().forEach(t -> t.setId(UUID.randomUUID())); });
        CohortGroup groupA = grouped.getGroups().get(0), groupB = grouped.getGroups().get(1);
        Student inB = Student.builder().id(UUID.randomUUID()).status(Status.ACTIVE).cohort(grouped).program(program)
                .group(groupB).track(groupB.getTracks().get(0)).build();
        when(cohortRepository.findByIdAndDeletedAtIsNull(grouped.getId())).thenReturn(Optional.of(grouped));
        when(sessionRepository.findByGroupIdAndSessionDate(groupA.getId(), TODAY)).thenReturn(Optional.empty());
        when(studentRepository.findAllById(anyList())).thenReturn(List.of(inB));

        assertThrows(IllegalArgumentException.class, () -> service.saveRegister(program.getId(), grouped.getId(), null,
                TODAY, register(entry(inB, AttendanceStatus.PRESENT)), admin), "groupId is required with several groups");

        AttendanceRegisterResponse response = service.saveRegister(program.getId(), grouped.getId(), groupA.getId(), TODAY,
                register(entry(inB, AttendanceStatus.PRESENT)), admin);

        assertEquals(List.of(new SkippedStudent(inB.getId(), SkippedStudent.Reason.NOT_IN_GROUP)), response.getSkipped());
        assertEquals(groupA.getId(), response.getGroupId());
    }

    @Test
    void givenStudentWhoJoinedLater_whenMarkedBeforeJoining_thenSkippedNotEnrolled() {
        Student late = student(Status.ACTIVE, cohort);
        late.setEnrolledOn(TODAY.minusDays(1));
        when(sessionRepository.findByGroupIdAndSessionDate(group.getId(), TODAY.minusDays(2))).thenReturn(Optional.empty());
        when(studentRepository.findAllById(anyList())).thenReturn(List.of(late));

        AttendanceRegisterResponse response = service.saveRegister(program.getId(), cohort.getId(), null, TODAY.minusDays(2),
                register(entry(late, AttendanceStatus.PRESENT)), admin);

        assertEquals(List.of(new SkippedStudent(late.getId(), SkippedStudent.Reason.NOT_ENROLLED)), response.getSkipped());
    }

    @Test
    void givenNewClassDay_whenSaved_thenOtherStudentsOfTheGroupAreRescored() {
        Student marked = student(Status.ACTIVE, cohort);
        Student notYetMarked = student(Status.ACTIVE, cohort);
        when(sessionRepository.findByGroupIdAndSessionDate(group.getId(), TODAY)).thenReturn(Optional.empty());
        when(studentRepository.findAllById(anyList())).thenReturn(List.of(marked));
        when(studentRepository.findByCohort_IdAndDeletedAtIsNullOrderByStudentFirstNameAscStudentLastNameAsc(cohort.getId()))
                .thenReturn(List.of(marked, notYetMarked));

        service.saveRegister(program.getId(), cohort.getId(), null, TODAY, register(entry(marked, AttendanceStatus.PRESENT)), trainer);

        verify(participantService).updateProgress(marked, program);
        verify(participantService).updateProgress(notYetMarked, program);
        verify(alertService, times(1)).evaluate(any(), any(), any(), any());
    }

    private Attendance row(Student s, AttendanceSession session, AttendanceStatus status) {
        return Attendance.builder().attendanceId(UUID.randomUUID()).session(session).student(s).program(program)
                .cohort(cohort).attendanceRecordedDate(TODAY).attendanceStatus(status).build();
    }
}
