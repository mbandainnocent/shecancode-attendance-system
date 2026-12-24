package com.shecancode.attendence.registration.service;

import com.shecancode.attendence.Attendence.Repo.AttendanceAlertRepository;
import com.shecancode.attendence.Attendence.Repo.AttendanceSessionRepository;
import com.shecancode.attendence.registration.Enum.LifecycleStatus;
import com.shecancode.attendence.registration.Enum.Status;
import com.shecancode.attendence.registration.Exception.CohortAlreadyExistException;
import com.shecancode.attendence.registration.Exception.CohortNotFoundException;
import com.shecancode.attendence.registration.Exception.ErrorResponse;
import com.shecancode.attendence.registration.Exception.FieldValidationException;
import com.shecancode.attendence.registration.Exception.ProgramNotFoundException;
import com.shecancode.attendence.registration.Exception.ReadOnlyException;
import com.shecancode.attendence.registration.Exception.ResourceInUseException;
import com.shecancode.attendence.registration.Mapper.CohortMapper;
import com.shecancode.attendence.registration.Mapper.StudentMapper;
import com.shecancode.attendence.registration.Model.Cohort;
import com.shecancode.attendence.registration.Model.Program;
import com.shecancode.attendence.registration.Repository.CohortRepository;
import com.shecancode.attendence.registration.Repository.ProgramRepository;
import com.shecancode.attendence.registration.Repository.StudentRepository;
import com.shecancode.attendence.registration.Repository.StudentSpecs;
import com.shecancode.attendence.registration.dao.CohortProgressResponse;
import com.shecancode.attendence.registration.dao.CohortRequestDao;
import com.shecancode.attendence.registration.dao.CohortResponseDao;
import com.shecancode.attendence.registration.dao.StudentResponseDao;
import com.shecancode.attendence.registration.util.LoggingUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@Transactional
public class CohortService {

    private final CohortRepository cohortRepository;
    private final ProgramRepository programRepository;
    private final StudentRepository studentRepository;
    private final StudentSyncPublisher syncPublisher;
    private final AttendanceSessionRepository sessionRepository;
    private final AttendanceAlertRepository alertRepository;
    private final Clock clock;

    public CohortService(CohortRepository cohortRepository, ProgramRepository programRepository,
                         StudentRepository studentRepository, StudentSyncPublisher syncPublisher,
                         AttendanceSessionRepository sessionRepository,
                         AttendanceAlertRepository alertRepository, Clock clock) {
        this.cohortRepository = cohortRepository;
        this.programRepository = programRepository;
        this.studentRepository = studentRepository;
        this.syncPublisher = syncPublisher;
        this.sessionRepository = sessionRepository;
        this.alertRepository = alertRepository;
        this.clock = clock;
    }

    public CohortResponseDao createCohort(CohortRequestDao cohortRequestDao) {
        log.info("Starting cohort creation for: {}", LoggingUtils.sanitizeForLogging(cohortRequestDao.getCohortNumber()));

        if (cohortRequestDao.getCohortNumber() == null || cohortRequestDao.getCohortNumber().isBlank()){
            throw new FieldValidationException("cohortNumber", "Cohort number is required");
        }
        if (cohortRequestDao.getProgramId() == null) {
            throw new FieldValidationException("programId", "programId is required");
        }

        Program program = programRepository.findByIdAndDeletedAtIsNull(cohortRequestDao.getProgramId())
                .orElseThrow(() -> new ProgramNotFoundException(
                        "Program [" + LoggingUtils.sanitizeForLogging(String.valueOf(cohortRequestDao.getProgramId())) + "] not found."));

        if (program.isClosed()) {
            throw new ReadOnlyException("Program '" + program.getProgramName() + "' is closed; reopen it to add cohorts.");
        }

        if (cohortRepository.existsByProgram_IdAndCohortNumber(cohortRequestDao.getProgramId(), cohortRequestDao.getCohortNumber())) {
            throw new CohortAlreadyExistException("Cohort " + LoggingUtils.sanitizeForLogging(cohortRequestDao.getCohortNumber()) + " already exists in program " + LoggingUtils.sanitizeForLogging(program.getProgramName()));
        }

        if (cohortRequestDao.getStipendEligible() == null) {
            throw new FieldValidationException("stipendEligible", "Decide whether this cohort is eligible for a stipend");
        }

        validateStipend(cohortRequestDao.getStipendEligible(), cohortRequestDao.getStipendAmount());
        validateDates(cohortRequestDao.getStartDate(), cohortRequestDao.getEndDate(), program);
        Cohort cohort = Cohort.builder()
                .id(UUID.randomUUID())
                .cohortNumber(cohortRequestDao.getCohortNumber())
                .startDate(cohortRequestDao.getStartDate())
                .endDate(cohortRequestDao.getEndDate())
                .program(program)
                .stipendEligible(cohortRequestDao.getStipendEligible())
                .stipendAmount(cohortRequestDao.getStipendAmount())
                .stipendCurrency(cohortRequestDao.getStipendCurrency() != null
                        ? cohortRequestDao.getStipendCurrency() : Cohort.DEFAULT_CURRENCY)
                .build();
        // "Will this cohort have groups?" is answered before the dates; no answer means no groups.
        CohortGroupService.buildStructure(cohort, cohortRequestDao.getHasGroups(), cohortRequestDao.getGroups());

        Cohort savedCohort = cohortRepository.save(cohort);
        log.info("Cohort created successfully: {}", LoggingUtils.sanitizeForLogging(savedCohort.getCohortNumber()));
        return CohortMapper.toCohortResponseDao(savedCohort);
    }

    /** Both filters are optional. */
    @Transactional(readOnly = true)
    public List<CohortResponseDao> getAllCohorts(UUID programId, LifecycleStatus status) {
        Specification<Cohort> spec = (root, query, cb) -> cb.isNull(root.get("deletedAt"));
        if (programId != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("program").get("id"), programId));
        }
        if (status != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), status));
        }
        Map<UUID, Long> participants = ProgramService.counts(studentRepository.countByCohortWithStatus(Status.ACTIVE));
        return cohortRepository.findAll(spec, Sort.by(Sort.Direction.DESC, "startDate")).stream()
                .map(cohort -> {
                    CohortResponseDao response = CohortMapper.toCohortResponseDao(cohort);
                    response.setParticipantCount(participants.getOrDefault(cohort.getId(), 0L));
                    return response;
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public CohortResponseDao getCohortById(UUID cohortId) {
        CohortResponseDao response = CohortMapper.toCohortResponseDao(findCohort(cohortId));
        response.setParticipantCount(studentRepository.countByCohort_IdAndStatusAndDeletedAtIsNull(cohortId, Status.ACTIVE));
        return response;
    }

    /**
     * Updates number, dates and stipend settings (each kept when omitted). The cohort can be moved
     * to another program (to correct a mistake) only while it has no attendance: its students move
     * with it. Dates must lie within the (target) program's dates.
     */
    public CohortResponseDao updateCohort(UUID cohortId, CohortRequestDao request) {
        Cohort cohort = findCohort(cohortId);
        requireWritable(cohort);
        Program program = cohort.getProgram();
        boolean moving = request.getProgramId() != null && !request.getProgramId().equals(program.getId());
        if (moving) {
            program = programRepository.findByIdAndDeletedAtIsNull(request.getProgramId())
                    .orElseThrow(() -> new FieldValidationException("programId",
                            "Program " + request.getProgramId() + " not found"));
            if (program.isClosed()) {
                throw new ReadOnlyException("Program '" + program.getProgramName() + "' is closed; reopen it to move cohorts into it.");
            }
            if (sessionRepository.existsByCohort_Id(cohortId)) {
                throw new ResourceInUseException("Cohort " + cohort.getCohortNumber() + " already has attendance, "
                        + "so it cannot be moved to another program. Create the cohort in the right program instead.");
            }
        }
        String cohortNumber = request.getCohortNumber() != null ? request.getCohortNumber() : cohort.getCohortNumber();
        if (moving ? cohortRepository.existsByProgram_IdAndCohortNumber(program.getId(), cohortNumber)
                : cohortRepository.existsByProgram_IdAndCohortNumberAndIdNot(program.getId(), cohortNumber, cohortId)) {
            throw new CohortAlreadyExistException("Cohort " + LoggingUtils.sanitizeForLogging(cohortNumber)
                    + " already exists in program " + LoggingUtils.sanitizeForLogging(program.getProgramName()));
        }
        LocalDate startDate = request.getStartDate() != null ? request.getStartDate() : cohort.getStartDate();
        LocalDate endDate = request.getEndDate() != null ? request.getEndDate() : cohort.getEndDate();
        validateDates(startDate, endDate, program);

        boolean eligible = request.getStipendEligible() != null
                ? request.getStipendEligible() : cohort.isStipendEligible();
        BigDecimal amount = request.getStipendAmount() != null
                ? request.getStipendAmount() : cohort.getStipendAmount();
        if (!eligible) {
            amount = request.getStipendAmount();
        }
        validateStipend(eligible, amount);
        cohort.setStipendAmount(amount);
        if (request.getStipendCurrency() != null) {
            cohort.setStipendCurrency(request.getStipendCurrency());
        }
        cohort.setCohortNumber(cohortNumber);
        cohort.setStartDate(startDate);
        cohort.setEndDate(endDate);
        if (request.getStipendEligible() != null) {
            cohort.setStipendEligible(request.getStipendEligible());
        }
        var students = studentRepository.findByCohort_IdAndDeletedAtIsNullOrderByStudentFirstNameAscStudentLastNameAsc(cohortId);
        if (moving) {
            cohort.setProgram(program);
            for (var student : students) {
                student.setProgram(program);
            }
            studentRepository.saveAll(students);
            log.info("Cohort [{}] moved to program [{}] with {} student(s)", cohortId, program.getId(), students.size());
        }
        log.info("Cohort [{}] updated", cohortId);
        Cohort saved = cohortRepository.save(cohort);
        // Program, dates and stipend settings are copied into the stipend service per student.
        syncPublisher.studentsChanged(students);
        return CohortMapper.toCohortResponseDao(saved);
    }

    /** CLOSED makes the cohort read-only. It cannot be reopened while its program is closed. */
    public CohortResponseDao changeStatus(UUID cohortId, LifecycleStatus status) {
        Cohort cohort = findCohort(cohortId);
        if (status == LifecycleStatus.OPEN && cohort.getProgram().isClosed()) {
            throw new ReadOnlyException("Program '" + cohort.getProgram().getProgramName()
                    + "' is closed; reopen the program first.");
        }
        cohort.setStatus(status);
        log.info("Cohort [{}] is now {}", cohortId, status);
        return CohortMapper.toCohortResponseDao(cohortRepository.save(cohort));
    }

    /** Soft delete. Refused while the cohort still has students, so nothing is left orphaned. */
    public void deleteCohort(UUID cohortId) {
        Cohort cohort = findCohort(cohortId);
        requireWritable(cohort);
        long students = studentRepository.countByCohort_IdAndDeletedAtIsNull(cohortId);
        if (students > 0) {
            throw new ResourceInUseException("Cohort still has " + students + " student(s); move or delete them first.");
        }
        Instant now = Instant.now();
        cohort.setDeletedAt(now);
        cohortRepository.save(cohort);
        // Students are deleted first (which resolves their alerts); this catches any left over.
        int resolved = alertRepository.resolveActiveForCohort(cohortId, now);
        log.info("Cohort [{}] deleted ({} active alert(s) resolved)", cohortId, resolved);
    }

    @Transactional(readOnly = true)
    public CohortProgressResponse getProgress(UUID cohortId) {
        Cohort cohort = findCohort(cohortId);
        return progress(cohort.getId(), cohort.getStartDate(), cohort.getEndDate(), LocalDate.now(clock));
    }

    @Transactional(readOnly = true)
    public List<StudentResponseDao> getParticipants(UUID cohortId, Status status) {
        findCohort(cohortId);
        return studentRepository.findAll(StudentSpecs.matching(null, cohortId, status, null),
                        Sort.by("studentFirstName", "studentLastName")).stream()
                .map(StudentMapper::toDTO)
                .toList();
    }

    static CohortProgressResponse progress(UUID cohortId, LocalDate start, LocalDate end, LocalDate today) {
        long totalDays = ChronoUnit.DAYS.between(start, end) + 1;
        int totalWeeks = (int) Math.ceil(totalDays / 7.0);
        long daysElapsed = Math.min(totalDays, Math.max(0, ChronoUnit.DAYS.between(start, today) + 1));
        long daysRemaining = Math.max(0, ChronoUnit.DAYS.between(today, end));

        int currentWeek;
        if (today.isBefore(start)) currentWeek = 0;
        else if (today.isAfter(end)) currentWeek = totalWeeks;
        else currentWeek = (int) (ChronoUnit.DAYS.between(start, today) / 7) + 1;

        double percentComplete = Math.round(daysElapsed * 1000.0 / totalDays) / 10.0;
        return new CohortProgressResponse(cohortId, start, end, currentWeek, totalWeeks,
                daysElapsed, daysRemaining, percentComplete);
    }

    private Cohort findCohort(UUID cohortId) {
        return cohortRepository.findByIdAndDeletedAtIsNull(cohortId)
                .orElseThrow(() -> new CohortNotFoundException("Cohort [" + cohortId + "] not found."));
    }

    private static void requireWritable(Cohort cohort) {
        if (cohort.isReadOnly()) {
            throw new ReadOnlyException("Cohort " + cohort.getCohortNumber() + " is closed; reopen it to make changes.");
        }
    }

    private static void validateStipend(boolean eligible, BigDecimal amount) {
        if (!eligible && amount != null) {
            throw new FieldValidationException("stipendAmount", "Must be omitted when the cohort is not stipend eligible");
        }
        if (eligible && (amount == null || amount.signum() <= 0)) {
            throw new FieldValidationException("stipendAmount", "A positive amount is required for stipend eligible cohorts");
        }
        if (amount != null && (amount.scale() > 2 || amount.precision() - amount.scale() > 17)) {
            throw new FieldValidationException("stipendAmount", "At most 17 integer digits and 2 decimal places");
        }
    }

    /** Start and end are required, in order, and within the program's dates (when the program has them). */
    static void validateDates(LocalDate start, LocalDate end, Program program) {
        List<ErrorResponse.FieldError> errors = new java.util.ArrayList<>();
        if (start == null) errors.add(new ErrorResponse.FieldError("startDate", "Start date is required"));
        if (end == null) errors.add(new ErrorResponse.FieldError("endDate", "End date is required"));
        if (start != null && end != null && end.isBefore(start)) {
            errors.add(new ErrorResponse.FieldError("endDate", "End date cannot be before start date (" + start + ")"));
        }
        LocalDate programStart = program == null ? null : program.getProgramStartDate();
        LocalDate programEnd = program == null ? null : program.getProgramEndDate();
        if (start != null && programStart != null && start.isBefore(programStart)) {
            errors.add(new ErrorResponse.FieldError("startDate", "Start date cannot be before the program starts ("
                    + programStart + ")"));
        }
        if (end != null && programEnd != null && end.isAfter(programEnd)) {
            errors.add(new ErrorResponse.FieldError("endDate", "End date cannot be after the program ends ("
                    + programEnd + ")"));
        }
        if (!errors.isEmpty()) {
            throw new FieldValidationException(errors);
        }
    }
}
