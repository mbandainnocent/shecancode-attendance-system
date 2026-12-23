package com.shecancode.attendence.registration.service;

import com.shecancode.attendence.Attendence.Repo.AttendanceAlertRepository;
import com.shecancode.attendence.Attendence.Service.AttendanceScoreService;
import com.shecancode.attendence.registration.dao.StudentPlacementRequest;

import com.shecancode.attendence.Attendence.Service.AttendanceScore;
import com.shecancode.attendence.Attendence.dao.AttendanceSummaryDto;
import com.shecancode.attendence.auth.model.AppUser;
import com.shecancode.attendence.auth.repository.UserRepository;
import com.shecancode.attendence.registration.Enum.Status;
import com.shecancode.attendence.registration.Exception.InvalidStatusTransitionException;
import com.shecancode.attendence.registration.Exception.ReadOnlyException;
import com.shecancode.attendence.registration.Exception.StudentDroppedOutException;
import com.shecancode.attendence.registration.Exception.StudentNotFoundException;
import com.shecancode.attendence.registration.Mapper.StudentMapper;
import com.shecancode.attendence.registration.Model.Student;
import com.shecancode.attendence.registration.Model.StudentProfile;
import com.shecancode.attendence.registration.Repository.StudentProfileRepository;
import com.shecancode.attendence.registration.Repository.StudentRepository;
import com.shecancode.attendence.registration.Repository.StudentSpecs;
import com.shecancode.attendence.registration.dao.CompleteProfileRequest;
import com.shecancode.attendence.registration.dao.PageResponse;
import com.shecancode.attendence.registration.dao.StudentDetailResponse;
import com.shecancode.attendence.registration.dao.StudentResponseDao;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Admin-side student management. Status lifecycle:
 * <pre>
 *   PENDING  -> DROPPED_OUT            (ACTIVE is reached by the student activating)
 *   ACTIVE   -> INACTIVE | DROPPED_OUT | GRADUATED
 *   INACTIVE -> ACTIVE | DROPPED_OUT
 *   GRADUATED, DROPPED_OUT are final
 * </pre>
 * No change is allowed while the student's cohort (or its program) is closed.
 */
@Service
@Slf4j
public class StudentLifeCycleService {

    public static final int MAX_PAGE_SIZE = 100;

    private static final Map<Status, Set<Status>> ALLOWED = Map.of(
            Status.PENDING, Set.of(Status.DROPPED_OUT),
            Status.ACTIVE, Set.of(Status.INACTIVE, Status.DROPPED_OUT, Status.GRADUATED),
            Status.INACTIVE, Set.of(Status.ACTIVE, Status.DROPPED_OUT),
            Status.GRADUATED, Set.of(),
            Status.DROPPED_OUT, Set.of());

    private final StudentRepository repository;
    private final UserRepository userRepository;
    private final StudentProfileRepository profileRepository;
    private final StudentProfileService profileService;
    private final AttendanceScoreService scoreService;
    private final StudentSyncPublisher syncPublisher;
    private final AttendanceAlertRepository alertRepository;
    private final TermsService termsService;
    private final Clock clock;

    public StudentLifeCycleService(StudentRepository repository, UserRepository userRepository,
                                   StudentProfileRepository profileRepository,
                                   StudentProfileService profileService,
                                   AttendanceScoreService scoreService,
                                   StudentSyncPublisher syncPublisher,
                                   AttendanceAlertRepository alertRepository,
                                   TermsService termsService,
                                   Clock clock) {
        this.repository = repository;
        this.userRepository = userRepository;
        this.profileRepository = profileRepository;
        this.profileService = profileService;
        this.scoreService = scoreService;
        this.syncPublisher = syncPublisher;
        this.alertRepository = alertRepository;
        this.termsService = termsService;
        this.clock = clock;
    }

    /** All filters are optional; results are ordered by name. */
    @Transactional(readOnly = true)
    public PageResponse<StudentResponseDao> search(UUID programId, UUID cohortId, Status status, String search,
                                                   int page, int size) {
        return search(programId, cohortId, status, search, page, size, null);
    }

    /** Searches students, optionally limiting results to the caller's assigned cohorts. */
    @Transactional(readOnly = true)
    public PageResponse<StudentResponseDao> search(UUID programId, UUID cohortId, Status status, String search,
                                                   int page, int size, Collection<UUID> allowedCohortIds) {
        if (page < 0) throw new IllegalArgumentException("page must be 0 or more");
        if (size < 1 || size > MAX_PAGE_SIZE) throw new IllegalArgumentException("size must be between 1 and " + MAX_PAGE_SIZE);
        return PageResponse.of(
                repository.findAll(StudentSpecs.matching(programId, cohortId, status, search, allowedCohortIds),
                        PageRequest.of(page, size, Sort.by("studentFirstName", "studentLastName", "email"))),
                StudentMapper::toDTO);
    }

    @Transactional(readOnly = true)
    public StudentDetailResponse getStudent(UUID studentId) {
        Student student = findStudent(studentId);
        AttendanceScore score = scoreService.score(student);
        StudentProfile profile = profileRepository.findByStudent_Id(studentId).orElse(null);
        StudentResponseDao dto = StudentMapper.toDTO(student, profile);
        dto.setAgreement(termsService.latest(studentId));
        return new StudentDetailResponse(dto, AttendanceSummaryDto.of(score));
    }

    @Transactional
    public StudentResponseDao changeStatus(UUID studentId, Status newStatus) {
        Student student = findStudent(studentId);
        requireWritable(student);
        if (!ALLOWED.get(student.getStatus()).contains(newStatus)) {
            throw new InvalidStatusTransitionException(
                    "Cannot change a student from " + student.getStatus() + " to " + newStatus);
        }
        student.setStatus(newStatus);
        student.setStatusVersion(student.getStatusVersion() + 1);
        if (newStatus == Status.DROPPED_OUT) {
            // Last day of enrolment: attendance and stipend stop counting after it.
            student.setLeftOn(LocalDate.now(clock));
        }
        log.info("Student {} is now {}", studentId, newStatus);
        Student saved = repository.save(student);
        if (newStatus == Status.DROPPED_OUT) {
            syncPublisher.studentChanged(saved);
            syncPublisher.statusChanged(saved);
        }
        return StudentMapper.toDTO(saved);
    }

    /** Moves a student to another group and/or track of their cohort. Past records keep their group. */
    @Transactional
    public StudentResponseDao changePlacement(UUID studentId, StudentPlacementRequest request) {
        Student student = findStudent(studentId);
        requireWritable(student);
        if (student.getCohort() == null) {
            throw new IllegalArgumentException("Student " + studentId + " is not in a cohort");
        }
        CohortGroupService.Placement placement =
                CohortGroupService.resolvePlacement(student.getCohort(), request.getGroupId(), request.getTrackId());
        student.moveToGroup(placement.group(), LocalDate.now(clock));
        student.setTrack(placement.track());
        Student saved = repository.save(student);
        syncPublisher.studentChanged(saved);
        log.info("Student {} placed in group '{}', track '{}'", studentId,
                placement.group().getName(), placement.track().getName());
        return StudentMapper.toDTO(saved);
    }

    @Transactional
    public StudentResponseDao markDropout(UUID studentId) {
        Student student = findStudent(studentId);
        if (student.getStatus() == Status.DROPPED_OUT) {
            throw new StudentDroppedOutException("Student is already DROPPED_OUT");
        }
        return changeStatus(studentId, Status.DROPPED_OUT);
    }

    /** Admin edit of the profile fields. Email, program and cohort are not changed here. */
    @Transactional
    public StudentResponseDao updateStudent(UUID studentId, CompleteProfileRequest request) {
        Student student = findStudent(studentId);
        requireWritable(student);
        StudentProfile profile = profileService.save(student, request);
        if (student.getUser() != null) {
            student.getUser().setFullName(student.getFullName());
        }
        log.info("Student {} updated by admin", studentId);
        return StudentMapper.toDTO(repository.save(student), profile);
    }

    /**
     * Soft delete: hidden everywhere, attendance history kept, login disabled. The student's
     * active absence alerts are resolved, and the stipend service is told so it cancels the
     * student's unapproved stipends and stops calculating new ones.
     */
    @Transactional
    public void deleteStudent(UUID studentId) {
        Student student = findStudent(studentId);
        requireWritable(student);
        Instant now = Instant.now();
        student.setDeletedAt(now);
        student.setStatusVersion(student.getStatusVersion() + 1);
        AppUser user = student.getUser();
        if (user != null) {
            user.setEnabled(false);
            userRepository.save(user);
        }
        Student saved = repository.save(student);
        syncPublisher.studentDeleted(saved);
        int resolved = alertRepository.resolveActiveForStudent(studentId, now);
        log.info("Student {} deleted ({} active alert(s) resolved)", studentId, resolved);
    }

    private Student findStudent(UUID studentId) {
        return repository.findByIdAndDeletedAtIsNull(studentId)
                .orElseThrow(() -> new StudentNotFoundException("Student not found: " + studentId));
    }

    private static void requireWritable(Student student) {
        if (student.getCohort() != null && student.getCohort().isReadOnly()) {
            throw new ReadOnlyException("Cohort " + student.getCohort().getCohortNumber()
                    + " is closed; reopen it to change its students.");
        }
    }
}
