package com.shecancode.attendence.Attendence.Repo;

import com.shecancode.attendence.Attendence.Enum.AlertStatus;
import com.shecancode.attendence.Attendence.Enum.AlertType;
import com.shecancode.attendence.Attendence.Model.AttendanceAlert;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AttendanceAlertRepository extends JpaRepository<AttendanceAlert, UUID> {

    Optional<AttendanceAlert> findByStudentIdAndProgramIdAndAlertTypeAndStatus(
            UUID studentId, UUID programId, AlertType alertType, AlertStatus status);

    @EntityGraph(attributePaths = {"student", "program", "cohort"})
    List<AttendanceAlert> findByCohortIdAndStatusOrderByCreatedAtDesc(UUID cohortId, AlertStatus status);

    @EntityGraph(attributePaths = {"student", "program", "cohort"})
    List<AttendanceAlert> findByStatusOrderByCreatedAtDesc(AlertStatus status);

    /** Alerts of students and cohorts that still exist (soft-deleted ones are hidden everywhere). */
    @EntityGraph(attributePaths = {"student", "program", "cohort"})
    @Query("""
            select a from AttendanceAlert a
            where a.status = :status
              and a.student.deletedAt is null
              and a.cohort.deletedAt is null
            order by a.createdAt desc
            """)
    List<AttendanceAlert> findVisibleByStatus(@Param("status") AlertStatus status);

    @EntityGraph(attributePaths = {"student", "program", "cohort"})
    @Query("""
            select a from AttendanceAlert a
            where a.cohort.id = :cohortId
              and a.status = :status
              and a.student.deletedAt is null
              and a.cohort.deletedAt is null
            order by a.createdAt desc
            """)
    List<AttendanceAlert> findVisibleByCohortIdAndStatus(@Param("cohortId") UUID cohortId,
                                                         @Param("status") AlertStatus status);

    /** Resolves a student's ACTIVE alerts, e.g. when the student is deleted. */
    @Modifying(flushAutomatically = true)
    @Query("""
            update AttendanceAlert a set a.status = com.shecancode.attendence.Attendence.Enum.AlertStatus.RESOLVED,
                a.resolvedAt = :now
            where a.student.id = :studentId
              and a.status = com.shecancode.attendence.Attendence.Enum.AlertStatus.ACTIVE
            """)
    int resolveActiveForStudent(@Param("studentId") UUID studentId, @Param("now") Instant now);

    /** Resolves every ACTIVE alert of a cohort, e.g. when the cohort is deleted. */
    @Modifying(flushAutomatically = true)
    @Query("""
            update AttendanceAlert a set a.status = com.shecancode.attendence.Attendence.Enum.AlertStatus.RESOLVED,
                a.resolvedAt = :now
            where a.cohort.id = :cohortId
              and a.status = com.shecancode.attendence.Attendence.Enum.AlertStatus.ACTIVE
            """)
    int resolveActiveForCohort(@Param("cohortId") UUID cohortId, @Param("now") Instant now);

    // Loaded with everything the alert emails need, so the Kafka consumer can
    // work outside a transaction.
    @EntityGraph(attributePaths = {"student", "program", "cohort"})
    List<AttendanceAlert> findByIdIn(Collection<UUID> ids);
}
