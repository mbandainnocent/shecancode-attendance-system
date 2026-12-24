package com.shecancode.attendence.Attendence.Event;

import com.shecancode.attendence.registration.Model.Cohort;
import com.shecancode.attendence.registration.Model.CohortGroup;
import com.shecancode.attendence.registration.Model.CohortTrack;
import com.shecancode.attendence.registration.Model.Student;
import com.shecancode.attendence.registration.Event.StudentStatusChangedEvent;
import com.shecancode.attendence.registration.Event.StudentRegisteredEvent;
import com.shecancode.attendence.Attendence.Model.Attendance;
import com.shecancode.attendence.Attendence.Model.AttendanceAlert;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

@Component
public class OutboxEventFactory {

    private final EventSerializer eventSerializer;
    private final ZoneId businessZone;

    public OutboxEventFactory(EventSerializer eventSerializer, Clock clock) {
        this.eventSerializer = eventSerializer;
        this.businessZone = clock.getZone();
    }

    /** The student as the stipend service needs it; sent on enrolment and on every relevant change. */
    public OutboxEvent createStudentRegisteredEvent(Student student) {
        Cohort cohort = student.getCohort();
        CohortGroup group = student.getGroup();
        CohortTrack track = student.getTrack();
        var event = StudentRegisteredEvent.builder()
                .version(StudentRegisteredEvent.CURRENT_VERSION)
                .eventId(UUID.randomUUID())
                .studentId(student.getId())
                .firstName(student.getStudentFirstName())
                .lastName(student.getStudentLastName())
                .programId(student.getProgram().getId())
                .cohortId(cohort.getId())
                .registeredAt(Instant.now())
                .cohortStartDate(startOfDay(cohort.getStartDate()))
                .cohortEndDate(startOfDay(cohort.getEndDate()))
                .registrationDate(startOfDay(student.getEnrolledOn()))
                .stipendEligible(cohort.isStipendEligible())
                .monthlyStipendAmount(cohort.getStipendAmount())
                .stipendCurrency(cohort.getStipendCurrency())
                .groupId(group == null ? null : group.getId())
                .groupName(group == null ? null : group.getName())
                .groupMoves(student.getGroupMoves().stream()
                        .sorted(java.util.Comparator.comparing(
                                com.shecancode.attendence.registration.Model.GroupMove::getMovedOn)).toList())
                .trackId(track == null ? null : track.getId())
                .trackName(track == null ? null : track.getName())
                .enrolledOn(student.getEnrolledOn())
                .leftOn(student.getLeftOn())
                .timestamp(Instant.now())
                .build();
        return buildOutboxEvent(student.getId(), EventType.STUDENT_REGISTERED, event);
    }

    public OutboxEvent createStudentStatusChangedEvent(Student student) {
        var event = StudentStatusChangedEvent.builder()
                .version(student.getStatusVersion())
                .eventId(UUID.randomUUID())
                .studentId(student.getId())
                .status(student.getStatus().name())
                .effectiveDate(student.getLeftOn())
                .timestamp(Instant.now())
                .build();
        return buildOutboxEvent(student.getId(), EventType.STUDENT_STATUS_CHANGED, event);
    }

    /**
     * Tells the stipend service the student was deleted: their unapproved stipends are
     * cancelled and they leave every future calculation. Sent on the status topic, with the
     * student's (already incremented) status version, as status DELETED.
     */
    public OutboxEvent createStudentDeletedEvent(Student student) {
        var event = StudentStatusChangedEvent.builder()
                .version(student.getStatusVersion())
                .eventId(UUID.randomUUID())
                .studentId(student.getId())
                .status(StudentStatusChangedEvent.DELETED)
                .timestamp(Instant.now())
                .build();
        return buildOutboxEvent(student.getId(), EventType.STUDENT_STATUS_CHANGED, event);
    }

    private Instant startOfDay(LocalDate date) {
        return date == null ? null : date.atStartOfDay(businessZone).toInstant();
    }

    public OutboxEvent createAttendanceOutboxEvent(Attendance attendance) {
        return buildAttendanceEvent(attendance, EventType.ATTENDANCE_RECORDED);
    }

    public OutboxEvent createAttendanceUpdatedEvent(Attendance attendance) {
        return buildAttendanceEvent(attendance, EventType.ATTENDANCE_UPDATED);
    }

    /** One event for all alerts raised for one student in one save. */
    public OutboxEvent createAlertTriggeredEvent(List<AttendanceAlert> alerts) {
        AttendanceAlert first = alerts.get(0);
        AttendanceAlertEvent event = AttendanceAlertEvent.builder()
                .version(1)
                .eventId(UUID.randomUUID())
                .alertIds(alerts.stream().map(AttendanceAlert::getId).toList())
                .studentId(first.getStudent().getId())
                .programId(first.getProgram().getId())
                .cohortId(first.getCohort().getId())
                .triggeredOnDate(first.getTriggeredOnDate())
                .timestamp(Instant.now())
                .build();

        return buildOutboxEvent(first.getId(), EventType.ATTENDANCE_ALERT_TRIGGERED, event);
    }

    private OutboxEvent buildAttendanceEvent(Attendance attendance, EventType eventType) {
        AttendanceEvent event = AttendanceEvent.builder()
                .version(attendance.getRevision())
                .eventId(UUID.randomUUID())
                .attendanceId(attendance.getAttendanceId())
                .studentId(attendance.getStudent().getId())
                .programId(attendance.getProgram().getId())
                .cohortId(attendance.getCohort().getId())
                .groupId(attendance.getGroup() == null ? null : attendance.getGroup().getId())
                .trackId(attendance.getTrack() == null ? null : attendance.getTrack().getId())
                .sessionId(attendance.getSession() == null ? null : attendance.getSession().getId())
                .sessionTrainerName(attendance.getSession() == null ? null : attendance.getSession().getTakenByName())
                .attendanceStatus(attendance.getAttendanceStatus())
                .attendanceDate(attendance.getAttendanceRecordedDate())
                .checkInTime(attendance.getCheckInTime())
                .timestamp(Instant.now())
                .build();

        return buildOutboxEvent(attendance.getAttendanceId(), eventType, event);
    }

    private OutboxEvent buildOutboxEvent(UUID aggregateId, EventType eventType, Object event) {
        return OutboxEvent.builder()
                .id(UUID.randomUUID())
                .aggregateId(aggregateId)
                .eventType(eventType)
                .payload(eventSerializer.serialize(event))
                .status(OutboxStatus.PENDING)
                // createdAt is set automatically by @CreationTimestamp
                // processedAt remains null until successfully published
                .build();
    }
}
