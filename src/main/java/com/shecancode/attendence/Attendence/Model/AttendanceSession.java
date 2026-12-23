package com.shecancode.attendence.Attendence.Model;

import com.shecancode.attendence.registration.Model.Cohort;
import com.shecancode.attendence.registration.Model.CohortGroup;
import com.shecancode.attendence.registration.Model.Program;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * One class day for one group of a cohort. Every attendance row belongs to a session,
 * and a register can only exist once per group per date.
 */
@Entity
@Table(name = "attendance_session", uniqueConstraints = @UniqueConstraint(
        name = "uk_session_group_date", columnNames = {"group_id", "session_date"}))
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AttendanceSession {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "session_id")
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "cohort_id", nullable = false)
    private Cohort cohort;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "program_id", nullable = false)
    private Program program;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "group_id", nullable = false)
    private CohortGroup group;

    @Column(name = "session_date", nullable = false)
    private LocalDate sessionDate;

    @Column(name = "taken_by_id", nullable = false, updatable = false)
    private UUID takenById;

    @Column(name = "taken_by_name", nullable = false, updatable = false)
    private String takenByName;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    // Optimistic lock, bumped whenever the register changes. Exposed to clients as the register's
    // revision (version + 1; 0 means no register yet) and ETag, so two people editing the same
    // register cannot silently overwrite each other.
    // Must stay null until Hibernate persists the session: Spring Data treats an entity whose
    // @Version is set as already existing, and would merge a new register instead of inserting it.
    @Version
    @Column(name = "version", nullable = false, columnDefinition = "bigint not null default 0")
    private Long version;

    /** The register's revision as clients see it: 0 before it is saved, 1 once saved, +1 per change. */
    public long revision() {
        return version == null ? 0 : version + 1;
    }

    @PrePersist
    public void onCreate() {
        this.createdAt = LocalDateTime.now();
        this.updatedAt = LocalDateTime.now();
    }

    @PreUpdate
    public void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}
