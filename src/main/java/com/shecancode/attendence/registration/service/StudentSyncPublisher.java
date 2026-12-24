package com.shecancode.attendence.registration.service;

import com.shecancode.attendence.Attendence.Event.OutboxEventFactory;
import com.shecancode.attendence.Attendence.Event.OutboxRepository;
import com.shecancode.attendence.Attendence.Model.Attendance;
import com.shecancode.attendence.Attendence.Repo.AttendanceRepository;
import com.shecancode.attendence.registration.Model.Student;
import com.shecancode.attendence.registration.Repository.StudentRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Keeps the stipend service's copy of each student up to date through the outbox. Call it
 * in the same transaction as the change, so the event commits (or rolls back) with it.
 */
@Slf4j
@Component
public class StudentSyncPublisher {

    private final OutboxRepository outboxRepository;
    private final OutboxEventFactory eventFactory;
    private final StudentRepository studentRepository;
    private final AttendanceRepository attendanceRepository;

    static final int MAX_ATTENDANCE_RESYNC_DAYS = 366;

    public StudentSyncPublisher(OutboxRepository outboxRepository, OutboxEventFactory eventFactory,
                                StudentRepository studentRepository, AttendanceRepository attendanceRepository) {
        this.outboxRepository = outboxRepository;
        this.eventFactory = eventFactory;
        this.studentRepository = studentRepository;
        this.attendanceRepository = attendanceRepository;
    }

    public void studentChanged(Student student) {
        outboxRepository.save(eventFactory.createStudentRegisteredEvent(student));
    }

    public void studentsChanged(Collection<Student> students) {
        outboxRepository.saveAll(students.stream().map(eventFactory::createStudentRegisteredEvent).toList());
    }

    public void statusChanged(Student student) {
        outboxRepository.save(eventFactory.createStudentStatusChangedEvent(student));
    }

    /** Tells the stipend service the student was deleted. Bump the student's status version first. */
    public void studentDeleted(Student student) {
        outboxRepository.save(eventFactory.createStudentDeletedEvent(student));
    }

    /**
     * Re-sends every (non-deleted) student, with their status when they have dropped out, and
     * the deletion of every deleted student (the stipend service ignores deletions it already has).
     */
    @Transactional
    public int resyncAll() {
        var students = studentRepository.findByDeletedAtIsNull().stream()
                .filter(s -> s.getCohort() != null && s.getProgram() != null)
                .toList();
        studentsChanged(students);
        students.stream()
                .filter(s -> s.getStatus() == com.shecancode.attendence.registration.Enum.Status.DROPPED_OUT)
                .forEach(this::statusChanged);
        var deleted = studentRepository.findByDeletedAtIsNotNull();
        deleted.forEach(this::studentDeleted);
        log.info("Queued {} student(s) and {} deletion(s) for stipend resync", students.size(), deleted.size());
        return students.size();
    }

    /**
     * Re-sends every attendance record of a cohort between two dates (inclusive) at its current
     * revision. Repairs a stipend that was calculated from incomplete attendance (an event that
     * was never delivered): the stipend service ignores records it already holds at that revision,
     * stores the missing ones and recalculates the affected months.
     */
    @Transactional
    public int resyncAttendance(UUID cohortId, LocalDate from, LocalDate to) {
        if (cohortId == null || from == null || to == null) {
            throw new IllegalArgumentException("cohortId, from and to are required");
        }
        if (from.isAfter(to)) {
            throw new IllegalArgumentException("from (" + from + ") must not be after to (" + to + ")");
        }
        if (ChronoUnit.DAYS.between(from, to) >= MAX_ATTENDANCE_RESYNC_DAYS) {
            throw new IllegalArgumentException("At most " + MAX_ATTENDANCE_RESYNC_DAYS + " days can be re-sent at once");
        }
        Specification<Attendance> spec = (root, query, cb) -> cb.and(
                cb.equal(root.get("cohort").get("id"), cohortId),
                cb.between(root.get("attendanceRecordedDate"), from, to));
        List<Attendance> records = attendanceRepository.findAll(spec, Sort.by("attendanceRecordedDate"));
        outboxRepository.saveAll(records.stream().map(eventFactory::createAttendanceUpdatedEvent).toList());
        log.info("Queued {} attendance record(s) of cohort {} from {} to {} for stipend resync",
                records.size(), cohortId, from, to);
        return records.size();
    }
}
