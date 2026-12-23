package com.shecancode.attendence.Attendence.Service;

import com.shecancode.attendence.Attendence.Enum.AlertStatus;
import com.shecancode.attendence.Attendence.Enum.AlertType;
import com.shecancode.attendence.Attendence.Enum.AttendanceStatus;
import com.shecancode.attendence.Attendence.Event.OutboxEvent;
import com.shecancode.attendence.Attendence.Event.OutboxEventFactory;
import com.shecancode.attendence.Attendence.Event.OutboxRepository;
import com.shecancode.attendence.Attendence.Exception.AttendanceConflictException;
import com.shecancode.attendence.Attendence.Exception.AttendanceEditLockedException;
import com.shecancode.attendence.Attendence.Exception.RegisterChangedException;
import com.shecancode.attendence.Attendence.Mapper.AttendanceMapper;
import com.shecancode.attendence.Attendence.Model.Attendance;
import com.shecancode.attendence.Attendence.Model.AttendanceAlert;
import com.shecancode.attendence.Attendence.Model.AttendanceSession;
import com.shecancode.attendence.Attendence.Repo.AttendanceAlertRepository;
import com.shecancode.attendence.Attendence.Repo.AttendanceRepository;
import com.shecancode.attendence.Attendence.Repo.AttendanceSessionRepository;
import com.shecancode.attendence.Attendence.dao.*;
import com.shecancode.attendence.auth.model.AppUser;
import com.shecancode.attendence.auth.model.Role;
import com.shecancode.attendence.registration.Enum.Status;
import com.shecancode.attendence.registration.Exception.CohortProgramMismatchException;
import com.shecancode.attendence.registration.Exception.FieldValidationException;
import com.shecancode.attendence.registration.Exception.ProgramNotFoundException;
import com.shecancode.attendence.registration.Exception.ReadOnlyException;
import com.shecancode.attendence.registration.Exception.ResourceNotFoundException;
import com.shecancode.attendence.registration.Exception.StudentDroppedOutException;
import com.shecancode.attendence.registration.Exception.StudentNotActiveException;
import com.shecancode.attendence.registration.Exception.StudentNotFoundException;
import com.shecancode.attendence.registration.Model.Cohort;
import com.shecancode.attendence.registration.Model.CohortGroup;
import com.shecancode.attendence.registration.service.CohortGroupService;
import com.shecancode.attendence.registration.Model.Student;
import com.shecancode.attendence.auth.repository.UserRepository;
import com.shecancode.attendence.registration.Repository.CohortRepository;
import com.shecancode.attendence.registration.Repository.ProgramRepository;
import com.shecancode.attendence.registration.Repository.StudentRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
public class AttendanceService {

    static final int DEFAULT_REPORT_DAYS = 30;
    static final int MAX_REPORT_DAYS = 366;

    private final AttendanceRepository attendanceRepository;
    private final AttendanceSessionRepository sessionRepository;
    private final AttendanceAlertRepository alertRepository;
    private final ProgramRepository programRepository;
    private final StudentRepository studentRepository;
    private final CohortRepository cohortRepository;
    private final ParticipantService participantService;
    private final AttendanceScoreService scoreService;
    private final AttendanceAlertService alertService;
    private final OutboxRepository outboxRepository;
    private final OutboxEventFactory outboxEventFactory;
    private final UserRepository userRepository;
    private final Clock clock;

    public AttendanceService(AttendanceRepository attendanceRepository,
                             AttendanceSessionRepository sessionRepository,
                             AttendanceAlertRepository alertRepository,
                             ProgramRepository programRepository,
                             StudentRepository studentRepository,
                             CohortRepository cohortRepository,
                             ParticipantService participantService,
                             AttendanceScoreService scoreService,
                             AttendanceAlertService alertService,
                             OutboxRepository outboxRepository,
                             OutboxEventFactory outboxEventFactory,
                             UserRepository userRepository,
                             Clock clock) {
        this.attendanceRepository = attendanceRepository;
        this.sessionRepository = sessionRepository;
        this.alertRepository = alertRepository;
        this.programRepository = programRepository;
        this.studentRepository = studentRepository;
        this.cohortRepository = cohortRepository;
        this.participantService = participantService;
        this.scoreService = scoreService;
        this.alertService = alertService;
        this.outboxRepository = outboxRepository;
        this.outboxEventFactory = outboxEventFactory;
        this.userRepository = userRepository;
        this.clock = clock;
    }

    /**
     * Creates or updates the register for one group of a cohort on one date. Idempotent:
     * saving the same register twice changes nothing. Students who are unknown, in another
     * cohort or group, outside their enrolment or dropped out are skipped and reported
     * rather than failing the request.
     * <p>
     * Trainers work on today's register. For an earlier day (this month or last month) on
     * which the group met, they may only fill in students who have no record yet: those
     * unmarked days otherwise count as absences.
     *
     * @param groupId may be null when the cohort has a single group
     */
    @Transactional
    public AttendanceRegisterResponse saveRegister(UUID programId, UUID cohortId, UUID groupId, LocalDate date,
                                                   AttendanceRegisterRequest request, AppUser caller) {
        return saveRegister(programId, cohortId, groupId, date, request, caller, null);
    }

    /**
     * @param expectedRevision the register revision the caller last read (If-Match or expectedRevision);
     *                         null skips the check. A different current revision is refused with 412.
     */
    @Transactional
    public AttendanceRegisterResponse saveRegister(UUID programId, UUID cohortId, UUID groupId, LocalDate date,
                                                   AttendanceRegisterRequest request, AppUser caller,
                                                   Long expectedRevision) {
        Cohort cohort = loadCohort(programId, cohortId);
        if (cohort.isReadOnly()) {
            throw new ReadOnlyException("Cohort " + cohort.getCohortNumber() + " is closed; attendance can only be viewed.");
        }
        LocalDate today = LocalDate.now(clock);
        validateEntries(request.getStudents(), date, today, LocalTime.now(clock));
        validateDate(cohort, date, today);
        CohortGroup group = CohortGroupService.resolveGroup(cohort, groupId);

        Optional<AttendanceSession> existingSession = sessionRepository.findByGroupIdAndSessionDate(group.getId(), date);
        long currentRevision = existingSession.map(AttendanceSession::revision).orElse(0L);
        if (expectedRevision == null && request.getExpectedRevision() != null) {
            expectedRevision = request.getExpectedRevision();
        }
        if (expectedRevision != null && expectedRevision != currentRevision) {
            throw new RegisterChangedException("The register for " + date + " was changed by someone else (revision "
                    + currentRevision + ", you had " + expectedRevision + "). Reload it and apply your changes again.",
                    currentRevision);
        }
        boolean trainerBackfill = caller.getRole() == Role.TRAINER && !date.equals(today);
        if (trainerBackfill) {
            requireBackfillAllowed(existingSession.isPresent(), date, today);
        }
        AttendanceSession session = existingSession.orElseGet(() -> AttendanceSession.builder()
                .cohort(cohort)
                .program(cohort.getProgram())
                .group(group)
                .sessionDate(date)
                .takenById(caller.getId())
                .takenByName(AttendanceMapper.displayName(caller))
                .build());

        Map<UUID, Attendance> existingRecords = existingSession.isEmpty()
                ? Map.of()
                : attendanceRepository.findBySessionId(session.getId()).stream()
                        .collect(Collectors.toMap(a -> a.getStudent().getId(), Function.identity()));

        Map<UUID, Student> students = studentRepository.findAllById(
                        request.getStudents().stream().map(StudentAttendanceRequestDto::getStudentId).toList())
                .stream()
                .collect(Collectors.toMap(Student::getId, Function.identity()));

        List<Attendance> records = new ArrayList<>();
        List<Attendance> created = new ArrayList<>();
        List<Attendance> updated = new ArrayList<>();
        // Only a new or changed status can move the score or trip/clear an alert.
        List<Attendance> rescore = new ArrayList<>();
        List<SkippedStudent> skipped = new ArrayList<>();

        for (StudentAttendanceRequestDto dto : request.getStudents()) {
            Student student = students.get(dto.getStudentId());
            SkippedStudent.Reason skipReason = skipReason(student, programId, cohortId, group.getId(), date);
            if (skipReason != null) {
                skipped.add(new SkippedStudent(dto.getStudentId(), skipReason));
                continue;
            }

            Attendance record = existingRecords.get(student.getId());
            if (trainerBackfill && record != null && isChanged(record, dto)) {
                throw new AttendanceEditLockedException("Trainers can only fill in unmarked students for " + date
                        + "; ask an admin to change the existing record of student " + student.getId() + ".");
            }
            if (record == null) {
                record = AttendanceMapper.toAttendance(dto, student, session, caller);
                created.add(record);
                rescore.add(record);
            } else if (isChanged(record, dto)) {
                if (record.getAttendanceStatus() != dto.getAttendanceStatus()) rescore.add(record);
                AttendanceMapper.applyEntry(record, dto, caller);
                record.setRevision(record.getRevision() + 1);
                updated.add(record);
            }
            records.add(record);
        }

        try {
            if (existingSession.isEmpty()) {
                session = sessionRepository.saveAndFlush(session);
            } else if (!created.isEmpty() || !updated.isEmpty()) {
                // Dirty the register so its version is bumped and checked: a concurrent save of the
                // same register now fails instead of silently overwriting this one (or vice versa).
                session.setUpdatedAt(java.time.LocalDateTime.now());
            }
            attendanceRepository.saveAllAndFlush(records);
        } catch (DataIntegrityViolationException | OptimisticLockingFailureException e) {
            throw new AttendanceConflictException(
                    "Attendance for this cohort and date was saved by someone else at the same time. Reload and try again.", e);
        }

        List<OutboxEvent> events = new ArrayList<>();
        created.forEach(a -> events.add(outboxEventFactory.createAttendanceOutboxEvent(a)));
        updated.forEach(a -> events.add(outboxEventFactory.createAttendanceUpdatedEvent(a)));
        outboxRepository.saveAll(events);

        List<AttendanceAlert> alertsRaised = new ArrayList<>();
        Set<UUID> rescored = new HashSet<>();
        for (Attendance record : rescore) {
            AttendanceScore score = participantService.updateProgress(record.getStudent(), session.getProgram());
            alertsRaised.addAll(alertService.evaluate(record.getStudent(), session, score, caller));
            rescored.add(record.getStudent().getId());
        }
        if (existingSession.isEmpty()) {
            // A new class day: everyone in the group not marked yet now has an unmarked day.
            for (Student other : groupStudents(cohortId, group.getId())) {
                if (!rescored.contains(other.getId())) {
                    participantService.updateProgress(other, session.getProgram());
                }
            }
        }

        log.info("Register saved for cohort {} group '{}' on {} by {}: {} new, {} updated, {} skipped, {} alert(s)",
                cohortId, group.getName(), date, caller.getUsername(), created.size(), updated.size(), skipped.size(),
                alertsRaised.size());

        return AttendanceRegisterResponse.builder()
                .sessionId(session.getId())
                .programId(programId)
                .cohortId(cohortId)
                .groupId(group.getId())
                .groupName(group.getName())
                .sessionDate(date)
                .takenByName(session.getTakenByName())
                .takenByProfilePictureUrl(profilePictureOf(session.getTakenById()))
                .revision(session.revision())
                .records(records.stream().map(a -> AttendanceMapper.toResponseDTO(a, today, clock.getZone())).toList())
                .skipped(skipped)
                .alertsRaised(alertsRaised.stream().map(AttendanceMapper::toAlertResponse).toList())
                .build();
    }

    /**
     * Records (or re-records) one student's attendance on a date. Same rules as the
     * full register, but an ineligible student is an error rather than a skip.
     */
    @Transactional
    public StudentAttendanceSaveResponse saveStudentAttendance(UUID programId, UUID cohortId, LocalDate date,
                                                               UUID studentId, AttendanceEntryRequest request,
                                                               AppUser caller) {
        if (request.getAttendanceStatus() == null) {
            throw new IllegalArgumentException("attendanceStatus is required");
        }
        Student student = studentRepository.findByIdAndDeletedAtIsNull(studentId)
                .orElseThrow(() -> new StudentNotFoundException("Student not found: " + studentId));
        // The group they were in on that day, which is not the current one for a student who moved since.
        UUID groupId = GroupClassDays.groupOn(student.getGroup() == null ? null : student.getGroup().getId(),
                student.getGroupMoves(), date);
        return saveOne(programId, cohortId, groupId, date,
                toEntry(studentId, request.getAttendanceStatus(), request.getCheckInTime(), request.getRemarks()),
                caller);
    }

    /**
     * Partially updates one attendance record: fields left null keep their current
     * value. The trainer same-day rule applies to the record's date.
     */
    @Transactional
    public StudentAttendanceSaveResponse updateAttendance(UUID attendanceId, AttendanceEntryRequest request,
                                                          AppUser caller) {
        Attendance attendance = attendanceRepository.findById(attendanceId)
                .orElseThrow(() -> new ResourceNotFoundException("Attendance not found: " + attendanceId));

        StudentAttendanceRequestDto entry = toEntry(
                attendance.getStudent().getId(),
                request.getAttendanceStatus() != null ? request.getAttendanceStatus() : attendance.getAttendanceStatus(),
                request.getCheckInTime() != null ? request.getCheckInTime() : attendance.getCheckInTime(),
                request.getRemarks() != null ? request.getRemarks() : attendance.getRemarks());

        return saveOne(attendance.getProgram().getId(), attendance.getCohort().getId(),
                attendance.getGroup() == null ? null : attendance.getGroup().getId(),
                attendance.getAttendanceRecordedDate(), entry, caller);
    }

    /** Resolve the owning cohort before authorizing an id-addressed trainer operation. */
    @Transactional(readOnly = true)
    public UUID cohortIdForAttendance(UUID attendanceId) {
        return attendanceRepository.findById(attendanceId)
                .map(a -> a.getCohort() == null ? null : a.getCohort().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Attendance not found: " + attendanceId));
    }

    private StudentAttendanceSaveResponse saveOne(UUID programId, UUID cohortId, UUID groupId, LocalDate date,
                                                  StudentAttendanceRequestDto entry, AppUser caller) {
        AttendanceRegisterResponse result = saveRegister(
                programId, cohortId, groupId, date, new AttendanceRegisterRequest(List.of(entry)), caller);

        if (!result.getSkipped().isEmpty()) {
            UUID studentId = entry.getStudentId();
            switch (result.getSkipped().get(0).reason()) {
                case NOT_FOUND -> throw new StudentNotFoundException("Student not found: " + studentId);
                case NOT_IN_COHORT -> throw new StudentNotFoundException("Student " + studentId + " is not in this cohort");
                case NOT_IN_GROUP -> throw new StudentNotFoundException("Student " + studentId + " is not in this group");
                case NOT_ENROLLED -> throw new IllegalArgumentException(
                        "Student " + studentId + " was not enrolled on " + date);
                case DROPPED_OUT -> throw new StudentDroppedOutException("Student " + studentId + " has dropped out");
                case INACTIVE -> throw new StudentNotActiveException("Student " + studentId + " is inactive");
                case GRADUATED -> throw new StudentNotActiveException("Student " + studentId + " has graduated");
            }
        }
        return StudentAttendanceSaveResponse.builder()
                .record(result.getRecords().get(0))
                .alertsRaised(result.getAlertsRaised())
                .build();
    }

    private static StudentAttendanceRequestDto toEntry(UUID studentId, AttendanceStatus status,
                                                       LocalTime checkInTime, String remarks) {
        return StudentAttendanceRequestDto.builder()
                .studentId(studentId)
                .attendanceStatus(status)
                .checkInTime(checkInTime)
                .remarks(remarks)
                .build();
    }

    /** @param groupId may be null when the cohort has a single group */
    @Transactional(readOnly = true)
    public CohortRegisterResponse getRegister(UUID programId, UUID cohortId, UUID groupId, LocalDate date) {
        Cohort cohort = loadCohort(programId, cohortId);
        CohortGroup group = CohortGroupService.resolveGroup(cohort, groupId);
        Optional<AttendanceSession> session = sessionRepository.findByGroupIdAndSessionDate(group.getId(), date);

        Map<UUID, Attendance> records = session
                .map(s -> attendanceRepository.findBySessionId(s.getId()).stream()
                        .collect(Collectors.toMap(a -> a.getStudent().getId(), Function.identity())))
                .orElse(Map.of());

        List<CohortRegisterResponse.Entry> entries = groupStudents(cohortId, group.getId()).stream()
                .filter(student -> AttendanceScoreService.enrolment(student).contains(date)
                        || records.containsKey(student.getId()))
                .map(student -> {
                    Attendance a = records.get(student.getId());
                    return new CohortRegisterResponse.Entry(
                            student.getId(),
                            AttendanceMapper.studentName(student),
                            AttendanceMapper.profilePictureUrl(student),
                            student.getTrack() == null ? null : student.getTrack().getId(),
                            student.getTrack() == null ? null : student.getTrack().getName(),
                            a == null ? null : a.getAttendanceId(),
                            a == null ? null : a.getAttendanceStatus(),
                            a == null ? null : a.getCheckInTime(),
                            a == null ? null : a.getRemarks());
                })
                .toList();

        return CohortRegisterResponse.builder()
                .sessionId(session.map(AttendanceSession::getId).orElse(null))
                .programId(programId)
                .cohortId(cohortId)
                .groupId(group.getId())
                .groupName(group.getName())
                .sessionDate(date)
                .takenByName(session.map(AttendanceSession::getTakenByName).orElse(null))
                .takenByProfilePictureUrl(session.map(AttendanceSession::getTakenById).map(this::profilePictureOf).orElse(null))
                .revision(session.map(AttendanceSession::revision).orElse(0L))
                .entries(entries)
                .build();
    }

    @Transactional(readOnly = true)
    public CohortAttendanceSummaryResponse getCohortSummary(UUID programId, UUID cohortId) {
        Cohort cohort = loadCohort(programId, cohortId);
        List<Student> students = enrolledStudents(cohortId);

        Map<UUID, AttendanceScore> scores = scoreService.scoreCohort(cohortId, students);

        Map<UUID, List<AlertType>> activeAlerts = alertRepository
                .findByCohortIdAndStatusOrderByCreatedAtDesc(cohortId, AlertStatus.ACTIVE).stream()
                .collect(Collectors.groupingBy(a -> a.getStudent().getId(),
                        Collectors.mapping(AttendanceAlert::getAlertType, Collectors.toList())));

        List<CohortAttendanceSummaryResponse.StudentSummary> rows = students.stream()
                .map(student -> new CohortAttendanceSummaryResponse.StudentSummary(
                        student.getId(),
                        AttendanceMapper.studentName(student),
                        AttendanceMapper.profilePictureUrl(student),
                        student.getGroup() == null ? null : student.getGroup().getId(),
                        student.getGroup() == null ? null : student.getGroup().getName(),
                        student.getTrack() == null ? null : student.getTrack().getId(),
                        student.getTrack() == null ? null : student.getTrack().getName(),
                        AttendanceSummaryDto.of(scores.get(student.getId())),
                        activeAlerts.getOrDefault(student.getId(), List.of())))
                .toList();

        return CohortAttendanceSummaryResponse.builder()
                .programId(programId)
                .cohortId(cohortId)
                .cohortNumber(cohort.getCohortNumber())
                .students(rows)
                .build();
    }

    /** Attendance of one cohort over a date range, optionally for one student or status. */
    @Transactional(readOnly = true)
    public AttendanceReportResponse getCohortAttendance(UUID programId, UUID cohortId, LocalDate from, LocalDate to,
                                                        UUID studentId, AttendanceStatus status) {
        loadCohort(programId, cohortId);
        return report(programId, cohortId, from, to, studentId, status);
    }

    /** Attendance of a whole program over a date range, optionally for one cohort or status. */
    @Transactional(readOnly = true)
    public AttendanceReportResponse getProgramAttendance(UUID programId, LocalDate from, LocalDate to,
                                                         UUID cohortId, AttendanceStatus status) {
        programRepository.findByIdAndDeletedAtIsNull(programId)
                .orElseThrow(() -> new ProgramNotFoundException("Program [" + programId + "] not found."));
        if (cohortId != null) loadCohort(programId, cohortId);
        return report(programId, cohortId, from, to, null, status);
    }

    private AttendanceReportResponse report(UUID programId, UUID cohortId, LocalDate from, LocalDate to,
                                            UUID studentId, AttendanceStatus status) {
        LocalDate today = LocalDate.now(clock);
        LocalDate end = to != null ? to : today;
        LocalDate start = from != null ? from : end.minusDays(DEFAULT_REPORT_DAYS - 1);
        if (start.isAfter(end)) {
            throw new IllegalArgumentException("from (" + start + ") must not be after to (" + end + ")");
        }
        if (ChronoUnit.DAYS.between(start, end) >= MAX_REPORT_DAYS) {
            throw new IllegalArgumentException("A report can cover at most " + MAX_REPORT_DAYS + " days");
        }

        Specification<Attendance> spec = (root, query, cb) -> cb.and(
                cb.equal(root.get("program").get("id"), programId),
                cb.between(root.get("attendanceRecordedDate"), start, end));
        if (cohortId != null) spec = spec.and((root, query, cb) -> cb.equal(root.get("cohort").get("id"), cohortId));
        if (studentId != null) spec = spec.and((root, query, cb) -> cb.equal(root.get("student").get("id"), studentId));
        if (status != null) spec = spec.and((root, query, cb) -> cb.equal(root.get("attendanceStatus"), status));

        List<Attendance> records = attendanceRepository.findAll(spec, Sort.by(
                Sort.Order.desc("attendanceRecordedDate"),
                Sort.Order.asc("student.studentFirstName"),
                Sort.Order.asc("student.studentLastName")));

        return AttendanceReportResponse.builder()
                .programId(programId)
                .cohortId(cohortId)
                .from(start)
                .to(end)
                .totals(totals(records))
                .records(records.stream().map(a -> AttendanceMapper.toResponseDTO(a, today, clock.getZone())).toList())
                .build();
    }

    private static AttendanceReportResponse.Totals totals(List<Attendance> records) {
        Map<AttendanceStatus, Long> counts = records.stream()
                .collect(Collectors.groupingBy(Attendance::getAttendanceStatus, Collectors.counting()));
        int present = counts.getOrDefault(AttendanceStatus.PRESENT, 0L).intValue();
        int late = counts.getOrDefault(AttendanceStatus.LATE_PRESENT, 0L).intValue();
        int absent = counts.getOrDefault(AttendanceStatus.ABSENT, 0L).intValue();
        int communicated = counts.getOrDefault(AttendanceStatus.ABSENT_COMMUNICATED, 0L).intValue();
        int total = records.size();
        return new AttendanceReportResponse.Totals(total, present, late, absent, communicated,
                percent(present + late, total), percent(absent + communicated, total));
    }

    private static double percent(int part, int total) {
        return total == 0 ? 0 : Math.round(part * 1000.0 / total) / 10.0;
    }

    @Transactional(readOnly = true)
    public StudentAttendanceHistoryResponse getStudentHistory(UUID programId, UUID cohortId, UUID studentId) {
        loadCohort(programId, cohortId);
        Student student = studentRepository.findByIdAndDeletedAtIsNull(studentId)
                .orElseThrow(() -> new StudentNotFoundException("Student not found: " + studentId));
        if (student.getCohort() == null || !student.getCohort().getId().equals(cohortId)) {
            throw new StudentNotFoundException("Student " + studentId + " is not in this cohort");
        }
        return buildHistory(student);
    }

    /** The logged-in student's own attendance. */
    @Transactional(readOnly = true)
    public StudentAttendanceHistoryResponse getMyHistory(String username) {
        Student student = studentRepository.findByEmail(username)
                .orElseThrow(() -> new StudentNotFoundException("No student record for this account"));
        if (student.getProgram() == null) {
            throw new StudentNotFoundException("This student is not enrolled in a program");
        }
        return buildHistory(student);
    }

    @Transactional(readOnly = true)
    public List<AttendanceAlertResponse> getAlerts(UUID cohortId, AlertStatus status) {
        List<AttendanceAlert> alerts = cohortId == null
                ? alertRepository.findVisibleByStatus(status)
                : alertRepository.findVisibleByCohortIdAndStatus(cohortId, status);
        return alerts.stream().map(AttendanceMapper::toAlertResponse).toList();
    }

    private StudentAttendanceHistoryResponse buildHistory(Student student) {
        UUID programId = student.getProgram().getId();
        LocalDate today = LocalDate.now(clock);
        List<Attendance> history = attendanceRepository.findHistory(student.getId(), programId);
        AttendanceScore score = scoreService.score(student);

        return StudentAttendanceHistoryResponse.builder()
                .studentId(student.getId())
                .studentName(AttendanceMapper.studentName(student))
                .studentProfilePictureUrl(AttendanceMapper.profilePictureUrl(student))
                .programId(programId)
                .cohortId(student.getCohort() == null ? null : student.getCohort().getId())
                .groupId(student.getGroup() == null ? null : student.getGroup().getId())
                .groupName(student.getGroup() == null ? null : student.getGroup().getName())
                .trackId(student.getTrack() == null ? null : student.getTrack().getId())
                .trackName(student.getTrack() == null ? null : student.getTrack().getName())
                .classDays(score.classDays())
                .sessionsRecorded(score.sessionsRecorded())
                .absent(score.absent())
                .absentCommunicated(score.absentCommunicated())
                .late(score.late())
                .unmarked(score.unmarked())
                .effectiveAbsences(score.effectiveAbsences())
                .consecutiveAbsences(score.consecutiveAbsences())
                .months(score.months().stream().map(AttendanceSummaryDto.MonthSummary::of).toList())
                .attendancePoints(score.pointsKept())
                .attendancePercentage(score.percentage())
                .color(score.color())
                .records(history.stream().map(a -> AttendanceMapper.toResponseDTO(a, today, clock.getZone())).toList())
                .build();
    }

    private Cohort loadCohort(UUID programId, UUID cohortId) {
        Cohort cohort = cohortRepository.findByIdAndDeletedAtIsNull(cohortId)
                .orElseThrow(() -> new ResourceNotFoundException("Cohort not found: " + cohortId));
        if (!cohort.getProgram().getId().equals(programId)) {
            throw new CohortProgramMismatchException("Cohort " + cohortId + " does not belong to program " + programId);
        }
        return cohort;
    }

    /** Students who can be marked: PENDING (invited, not yet activated) and ACTIVE. */
    private List<Student> enrolledStudents(UUID cohortId) {
        return studentRepository.findByCohort_IdAndDeletedAtIsNullOrderByStudentFirstNameAscStudentLastNameAsc(cohortId)
                .stream()
                .filter(s -> s.getStatus() == Status.PENDING || s.getStatus() == Status.ACTIVE)
                .toList();
    }

    private List<Student> groupStudents(UUID cohortId, UUID groupId) {
        return enrolledStudents(cohortId).stream()
                .filter(s -> s.getGroup() != null && s.getGroup().getId().equals(groupId))
                .toList();
    }

    /**
     * A trainer may fill in a past day only when the group met that day and the day is in
     * this month or last month (so it can be fixed before last month's stipends are approved).
     */
    private static void requireBackfillAllowed(boolean groupMet, LocalDate date, LocalDate today) {
        LocalDate earliest = today.withDayOfMonth(1).minusMonths(1);
        if (!groupMet || date.isBefore(earliest)) {
            throw new AttendanceEditLockedException("Trainers can only take attendance for today (" + today
                    + "), or fill in unmarked students on a day since " + earliest
                    + " on which the group already has a register. Ask an admin to change " + date + ".");
        }
    }

    private static void validateDate(Cohort cohort, LocalDate date, LocalDate today) {
        if (date.isAfter(today)) {
            throw new IllegalArgumentException("Cannot take attendance for a future date (" + date + ")");
        }
        if (date.isBefore(cohort.getStartDate()) || date.isAfter(cohort.getEndDate())) {
            throw new IllegalArgumentException("Date " + date + " is outside the cohort's dates ("
                    + cohort.getStartDate() + " to " + cohort.getEndDate() + ")");
        }
    }

    /**
     * checkInTime is optional (the register screen may not collect arrival times, and a backdated
     * correction should not invent one); when given for today it cannot be in the future.
     */
    private static void validateEntries(List<StudentAttendanceRequestDto> entries, LocalDate date, LocalDate today,
                                        LocalTime now) {
        Set<UUID> seen = new HashSet<>();
        for (int i = 0; i < entries.size(); i++) {
            StudentAttendanceRequestDto dto = entries.get(i);
            if (!seen.add(dto.getStudentId())) {
                throw new FieldValidationException("students[" + i + "].studentId",
                        "Student " + dto.getStudentId() + " appears more than once");
            }
            if (dto.getAttendanceStatus().allowsCheckInTime() && dto.getCheckInTime() != null
                    && date.equals(today) && dto.getCheckInTime().isAfter(now)) {
                throw new FieldValidationException("students[" + i + "].checkInTime",
                        "Check-in time " + dto.getCheckInTime() + " is in the future");
            }
        }
    }

    private static SkippedStudent.Reason skipReason(Student student, UUID programId, UUID cohortId, UUID groupId,
                                                    LocalDate date) {
        if (student == null || student.getDeletedAt() != null) return SkippedStudent.Reason.NOT_FOUND;
        if (student.getStatus() == Status.DROPPED_OUT) return SkippedStudent.Reason.DROPPED_OUT;
        if (student.getStatus() == Status.INACTIVE) return SkippedStudent.Reason.INACTIVE;
        if (student.getStatus() == Status.GRADUATED) return SkippedStudent.Reason.GRADUATED;
        boolean inCohort = student.getCohort() != null && student.getCohort().getId().equals(cohortId)
                && student.getProgram() != null && student.getProgram().getId().equals(programId);
        if (!inCohort) return SkippedStudent.Reason.NOT_IN_COHORT;
        boolean inGroup = student.getGroup() != null && student.getGroup().getId().equals(groupId);
        // Their earlier group's register can still be corrected for the days they were in it.
        boolean wasInGroup = student.getGroupMoves().stream()
                .anyMatch(m -> m.getFromGroupId().equals(groupId) && !date.isAfter(m.getMovedOn()));
        if (!inGroup && !wasInGroup) {
            return SkippedStudent.Reason.NOT_IN_GROUP;
        }
        return AttendanceScoreService.enrolment(student).contains(date) ? null : SkippedStudent.Reason.NOT_ENROLLED;
    }

    private static boolean isChanged(Attendance record, StudentAttendanceRequestDto dto) {
        Object newCheckIn = dto.getAttendanceStatus().allowsCheckInTime() ? dto.getCheckInTime() : null;
        return record.getAttendanceStatus() != dto.getAttendanceStatus()
                || !Objects.equals(record.getCheckInTime(), newCheckIn)
                || !Objects.equals(record.getRemarks(), dto.getRemarks());
    }

    /** Profile picture of a staff member (who took a register); null when unknown or none. */
    private String profilePictureOf(UUID userId) {
        return userId == null ? null
                : userRepository.findById(userId).map(com.shecancode.attendence.auth.model.AppUser::getProfilePictureUrl).orElse(null);
    }
}
