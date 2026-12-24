package com.shecancode.attendence.Attendence.Service;

import com.shecancode.attendence.Attendence.Enum.AttendanceStatus;
import com.shecancode.attendence.Attendence.Mapper.AttendanceMapper;
import com.shecancode.attendence.Attendence.Model.AttendanceSession;
import com.shecancode.attendence.Attendence.Repo.AttendanceRepository;
import com.shecancode.attendence.Attendence.Repo.AttendanceSessionRepository;
import com.shecancode.attendence.Attendence.dao.UnmarkedAttendanceResponse;
import com.shecancode.attendence.Attendence.dao.UnmarkedAttendanceResponse.UnmarkedDay;
import com.shecancode.attendence.registration.Enum.Status;
import com.shecancode.attendence.registration.Exception.CohortProgramMismatchException;
import com.shecancode.attendence.registration.Exception.ResourceNotFoundException;
import com.shecancode.attendence.registration.Model.Cohort;
import com.shecancode.attendence.registration.Model.CohortGroup;
import com.shecancode.attendence.registration.Model.Student;
import com.shecancode.attendence.registration.Repository.CohortRepository;
import com.shecancode.attendence.registration.Repository.StudentRepository;
import com.shecancode.attendence.registration.service.CohortGroupService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;

/**
 * Lists every student with no record on a day their group met, so trainers can fix it
 * before the month's stipends are calculated. Uses the same rules as the score, so each
 * day listed here is exactly one absence charged.
 */
@Service
public class UnmarkedAttendanceService {

    private final CohortRepository cohortRepository;
    private final StudentRepository studentRepository;
    private final AttendanceRepository attendanceRepository;
    private final AttendanceSessionRepository sessionRepository;
    private final Clock clock;

    public UnmarkedAttendanceService(CohortRepository cohortRepository, StudentRepository studentRepository,
                                     AttendanceRepository attendanceRepository,
                                     AttendanceSessionRepository sessionRepository, Clock clock) {
        this.cohortRepository = cohortRepository;
        this.studentRepository = studentRepository;
        this.attendanceRepository = attendanceRepository;
        this.sessionRepository = sessionRepository;
        this.clock = clock;
    }

    /**
     * @param month   defaults to the current month
     * @param groupId optional: only this group
     */
    @Transactional(readOnly = true)
    public UnmarkedAttendanceResponse findUnmarked(UUID programId, UUID cohortId, YearMonth month, UUID groupId) {
        Cohort cohort = cohortRepository.findByIdAndDeletedAtIsNull(cohortId)
                .orElseThrow(() -> new ResourceNotFoundException("Cohort not found: " + cohortId));
        if (!cohort.getProgram().getId().equals(programId)) {
            throw new CohortProgramMismatchException("Cohort " + cohortId + " does not belong to program " + programId);
        }
        YearMonth period = month != null ? month : YearMonth.now(clock);
        LocalDate from = period.atDay(1);
        LocalDate to = period.atEndOfMonth();
        UUID onlyGroup = groupId == null ? null : CohortGroupService.resolveGroup(cohort, groupId).getId();

        // Students who can still be marked; dropped-out students' earlier days are reported by the stipend run.
        List<Student> students = studentRepository
                .findByCohort_IdAndDeletedAtIsNullOrderByStudentFirstNameAscStudentLastNameAsc(cohortId).stream()
                .filter(s -> s.getStatus() == Status.PENDING || s.getStatus() == Status.ACTIVE)
                .filter(s -> s.getGroup() != null)
                .toList();

        Map<UUID, Set<LocalDate>> groupDays = new HashMap<>();
        for (Object[] row : attendanceRepository.findClassDaysByCohort(cohortId)) {
            LocalDate day = (LocalDate) row[1];
            if (!day.isBefore(from) && !day.isAfter(to)) {
                groupDays.computeIfAbsent((UUID) row[0], k -> new TreeSet<>()).add(day);
            }
        }
        Map<UUID, Map<LocalDate, AttendanceStatus>> records = new HashMap<>();
        for (Object[] row : attendanceRepository.findStatusesByCohort(cohortId)) {
            LocalDate day = (LocalDate) row[1];
            if (!day.isBefore(from) && !day.isAfter(to)) {
                records.computeIfAbsent((UUID) row[0], k -> new HashMap<>()).put(day, (AttendanceStatus) row[2]);
            }
        }
        Map<String, String> trainers = new HashMap<>();
        if (!groupDays.isEmpty()) {
            for (AttendanceSession s : sessionRepository.findByGroupIdInAndSessionDateBetween(groupDays.keySet(), from, to)) {
                trainers.put(s.getGroup().getId() + "|" + s.getSessionDate(), s.getTakenByName());
            }
        }

        Map<UUID, String> groupNames = new HashMap<>();
        cohort.getGroups().forEach(g -> groupNames.put(g.getId(), g.getName()));
        List<UnmarkedDay> unmarked = new ArrayList<>();
        for (Student student : students) {
            AttendanceScoreService.Enrolment enrolment = AttendanceScoreService.enrolment(student);
            // A student who changed group is listed under the group they were in on the day.
            SortedMap<LocalDate, UUID> groupOf = GroupClassDays.of(student.getGroup().getId(),
                    student.getGroupMoves(), id -> groupDays.getOrDefault(id, Set.of()));
            List<LocalDate> days = groupOf.keySet().stream().filter(enrolment::contains).toList();
            Map<LocalDate, AttendanceStatus> own = records.getOrDefault(student.getId(), Map.of());
            for (LocalDate day : AttendanceRules.tally(days, own).unmarkedDates()) {
                UUID dayGroup = groupOf.get(day);
                if (onlyGroup != null && !onlyGroup.equals(dayGroup)) continue;
                unmarked.add(new UnmarkedDay(student.getId(), AttendanceMapper.studentName(student),
                        AttendanceMapper.profilePictureUrl(student),
                        dayGroup, groupNames.getOrDefault(dayGroup, ""),
                        student.getTrack() == null ? null : student.getTrack().getId(),
                        student.getTrack() == null ? null : student.getTrack().getName(),
                        day, trainers.get(dayGroup + "|" + day)));
            }
        }
        unmarked.sort(Comparator.comparing(UnmarkedDay::date).thenComparing(UnmarkedDay::groupName)
                .thenComparing(UnmarkedDay::studentName, Comparator.nullsLast(Comparator.naturalOrder())));
        return new UnmarkedAttendanceResponse(programId, cohortId, cohort.getCohortNumber(), period,
                unmarked.size(), unmarked);
    }
}
