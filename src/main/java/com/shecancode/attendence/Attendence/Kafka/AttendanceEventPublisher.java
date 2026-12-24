package com.shecancode.attendence.Attendence.Kafka;

import com.shecancode.attendence.registration.Event.StudentRegisteredEvent;
import com.shecancode.attendence.registration.Event.StudentStatusChangedEvent;
import com.shecancode.attendence.Attendence.Event.OutboxRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shecancode.attendence.Attendence.Event.AttendanceAlertEvent;
import com.shecancode.attendence.Attendence.Event.AttendanceEvent;
import com.shecancode.attendence.Attendence.Event.OutboxEvent;
import com.shecancode.attendence.Attendence.Event.OutboxStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Slf4j
@RequiredArgsConstructor
@Service
public class AttendanceEventPublisher {

    // An event is abandoned only after this many failed attempts (about 4 minutes at one attempt
    // per 5s poll). An abandoned attendance event means the stipend service never sees that
    // record, so the limit is high; re-send with POST /api/v1/admin/stipend-sync/attendance.
    static final int MAX_RETRIES = 50;

    private final OutboxRepository outboxRepository;
    private final AttendanceProducer producer;
    private final ObjectMapper objectMapper;

    @Scheduled(fixedDelay = 5000)
    @Transactional
    public void publishPendingEvents() {

        List<OutboxEvent> eventList = outboxRepository.findTop200ByStatusInAndRetryCountLessThanOrderByCreatedAtAsc(
                List.of(OutboxStatus.PENDING, OutboxStatus.FAILED), MAX_RETRIES);
        if (eventList.isEmpty()) {
            return;
        }

        log.info("Found {} outbox event(s) to (re)publish.", eventList.size());
        for (OutboxEvent outbox : eventList) {
            try {
                publish(outbox);
                outbox.setStatus(OutboxStatus.SENT);
                outbox.setProcessedAt(Instant.now());
                outboxRepository.save(outbox);
            } catch (JsonProcessingException e) {
                // Unreadable payload: it will never publish, so move on to the next event.
                log.error("Failed to deserialize event payload for outbox id: {}", outbox.getId(), e);
                failOutboxEvent(outbox);
            } catch (Exception e) {
                // Kafka is most likely unavailable: stop here rather than burn every later event's
                // retries (and publish them out of order). The next poll starts again from this one.
                log.error("Failed to publish event for outbox id: {}; retrying on the next poll", outbox.getId(), e);
                failOutboxEvent(outbox);
                return;
            }
        }
    }

    private void publish(OutboxEvent outbox) throws Exception {
        switch (outbox.getEventType()) {
            case STUDENT_REGISTERED -> producer.sendStudentRegisteredEvent(
                    objectMapper.readValue(outbox.getPayload(),
                            StudentRegisteredEvent.class)).get();
            case STUDENT_STATUS_CHANGED -> producer.sendStudentStatusChangedEvent(
                    objectMapper.readValue(outbox.getPayload(), StudentStatusChangedEvent.class)).get();
            case ATTENDANCE_RECORDED, ATTENDANCE_UPDATED -> producer.sendAttendanceEvent(
                    objectMapper.readValue(outbox.getPayload(), AttendanceEvent.class)).get();
            case ATTENDANCE_ALERT_TRIGGERED -> producer.sendAlertEvent(
                    objectMapper.readValue(outbox.getPayload(), AttendanceAlertEvent.class)).get();
        }
    }

    private void failOutboxEvent(OutboxEvent outbox) {
        outbox.setStatus(OutboxStatus.FAILED);
        outbox.setRetryCount(outbox.getRetryCount() + 1);
        if (outbox.getRetryCount() >= MAX_RETRIES) {
            log.error("Outbox event {} exhausted {} retries; giving up.", outbox.getId(), MAX_RETRIES);
        }
        outboxRepository.save(outbox);
    }
}

