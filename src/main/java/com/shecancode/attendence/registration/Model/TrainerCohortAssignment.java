package com.shecancode.attendence.registration.Model;

import com.shecancode.attendence.auth.model.AppUser;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "trainer_cohort_assignments", uniqueConstraints = @UniqueConstraint(
        name = "uk_trainer_cohort_assignment", columnNames = {"trainer_id", "cohort_id"}))
@Getter
@Setter
@NoArgsConstructor
public class TrainerCohortAssignment {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "trainer_id", nullable = false)
    private AppUser trainer;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "cohort_id", nullable = false)
    private Cohort cohort;

    @Column(name = "assigned_at", nullable = false, updatable = false)
    private Instant assignedAt = Instant.now();

    public TrainerCohortAssignment(AppUser trainer, Cohort cohort) {
        this.trainer = trainer;
        this.cohort = cohort;
    }
}
