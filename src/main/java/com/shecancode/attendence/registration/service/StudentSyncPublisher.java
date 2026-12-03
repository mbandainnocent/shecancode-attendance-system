package com.shecancode.attendence.registration.service;

import com.shecancode.attendence.Attendence.Event.OutboxEventFactory;
import com.shecancode.attendence.Attendence.Event.OutboxRepository;
import com.shecancode.attendence.registration.Model.Student;
import com.shecancode.attendence.registration.Repository.StudentRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;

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

    public StudentSyncPublisher(OutboxRepository outboxRepository, OutboxEventFactory eventFactory,
                                StudentRepository studentRepository) {
        this.outboxRepository = outboxRepository;
        this.eventFactory = eventFactory;
        this.studentRepository = studentRepository;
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

    /** Re-sends every (non-deleted) student, with their status when they have dropped out. */
    @Transactional
    public int resyncAll() {
        var students = studentRepository.findByDeletedAtIsNull().stream()
                .filter(s -> s.getCohort() != null && s.getProgram() != null)
                .toList();
        studentsChanged(students);
        students.stream()
                .filter(s -> s.getStatus() == com.shecancode.attendence.registration.Enum.Status.DROPPED_OUT)
                .forEach(this::statusChanged);
        log.info("Queued {} student(s) for stipend resync", students.size());
        return students.size();
    }
}
