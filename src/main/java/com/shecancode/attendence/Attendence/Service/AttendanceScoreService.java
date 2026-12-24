package com.shecancode.attendence.Attendence.Service;

import com.shecancode.attendence.Attendence.Enum.AttendanceStatus;
import com.shecancode.attendence.Attendence.Model.Attendance;
import com.shecancode.attendence.Attendence.Repo.AttendanceRepository;
import com.shecancode.attendence.registration.Model.Cohort;
import com.shecancode.attendence.registration.Model.Student;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.*;

/**
 * Scores students with {@link AttendanceRules}: the class days are the days the student's
 * group met (anyone in the group has a record), limited to the student's enrolment. A
 * student is never charged for another group's days, or for days before they joined or
 * after they left. One who changed group answers for each group's days while they were in it.
 */
@Service
public class AttendanceScoreService {

    private final AttendanceRepository attendanceRepository;

    public AttendanceScoreService(AttendanceRepository attendanceRepository) {
        this.attendanceRepository = attendanceRepository;
    }

    /** First and last day (inclusive) the student can be charged for; either may be null (open). */
    public record Enrolment(LocalDate from, LocalDate to) {
        public boolean contains(LocalDate day) {
            return (from == null || !day.isBefore(from)) && (to == null || !day.isAfter(to));
        }
    }

    public static Enrolment enrolment(Student student) {
        Cohort cohort = student.getCohort();
        LocalDate from = later(cohort == null ? null : cohort.getStartDate(), student.getEnrolledOn());
        LocalDate to = earlier(cohort == null ? null : cohort.getEndDate(), student.getLeftOn());
        return new Enrolment(from, to);
    }

    @Transactional(readOnly = true)
    public AttendanceScore score(Student student) {
        if (student.getProgram() == null) {
            return AttendanceScore.empty();
        }
        Map<LocalDate, AttendanceStatus> records = new HashMap<>();
        for (Attendance a : attendanceRepository.findHistory(student.getId(), student.getProgram().getId())) {
            records.put(a.getAttendanceRecordedDate(), a.getAttendanceStatus());
        }
        Collection<LocalDate> groupDays = GroupClassDays.of(groupId(student), student.getGroupMoves(),
                attendanceRepository::findClassDaysByGroup).keySet();
        return score(student, groupDays, records);
    }

    /** Scores every given student of one cohort with two queries. */
    @Transactional(readOnly = true)
    public Map<UUID, AttendanceScore> scoreCohort(UUID cohortId, List<Student> students) {
        Map<UUID, Map<LocalDate, AttendanceStatus>> records = new HashMap<>();
        for (Object[] row : attendanceRepository.findStatusesByCohort(cohortId)) {
            records.computeIfAbsent((UUID) row[0], k -> new HashMap<>())
                    .put((LocalDate) row[1], (AttendanceStatus) row[2]);
        }
        Map<UUID, Set<LocalDate>> groupDays = classDaysByGroup(cohortId);

        Map<UUID, AttendanceScore> scores = new HashMap<>();
        for (Student student : students) {
            Collection<LocalDate> days = GroupClassDays.of(groupId(student), student.getGroupMoves(),
                    group -> groupDays.getOrDefault(group, Set.of())).keySet();
            scores.put(student.getId(), score(student, days, records.getOrDefault(student.getId(), Map.of())));
        }
        return scores;
    }

    public Map<UUID, Set<LocalDate>> classDaysByGroup(UUID cohortId) {
        Map<UUID, Set<LocalDate>> groupDays = new HashMap<>();
        for (Object[] row : attendanceRepository.findClassDaysByCohort(cohortId)) {
            groupDays.computeIfAbsent((UUID) row[0], k -> new TreeSet<>()).add((LocalDate) row[1]);
        }
        return groupDays;
    }

    static AttendanceScore score(Student student, Collection<LocalDate> groupDays,
                                 Map<LocalDate, AttendanceStatus> records) {
        Enrolment enrolment = enrolment(student);
        List<LocalDate> days = groupDays.stream().filter(enrolment::contains).toList();
        Map<LocalDate, AttendanceStatus> enrolled = new HashMap<>();
        records.forEach((day, status) -> {
            if (enrolment.contains(day)) enrolled.put(day, status);
        });
        return AttendanceScore.of(days, enrolled);
    }

    private static UUID groupId(Student student) {
        return student.getGroup() == null ? null : student.getGroup().getId();
    }

    private static LocalDate later(LocalDate a, LocalDate b) {
        if (a == null) return b;
        if (b == null) return a;
        return a.isAfter(b) ? a : b;
    }

    private static LocalDate earlier(LocalDate a, LocalDate b) {
        if (a == null) return b;
        if (b == null) return a;
        return a.isBefore(b) ? a : b;
    }
}
