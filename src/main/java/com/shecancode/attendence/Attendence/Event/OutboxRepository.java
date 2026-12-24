package com.shecancode.attendence.Attendence.Event;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface OutboxRepository extends JpaRepository<OutboxEvent, UUID> {
    List<OutboxEvent> findByStatus(OutboxStatus status);

    List<OutboxEvent> findByStatusInAndRetryCountLessThan(List<OutboxStatus> statuses, int retryCount);

    /** Oldest first, so events reach Kafka in the order they were written. */
    List<OutboxEvent> findTop200ByStatusInAndRetryCountLessThanOrderByCreatedAtAsc(List<OutboxStatus> statuses,
                                                                                  int retryCount);
}
