package com.shecancode.attendence.registration.Model;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/** A student's signature under one version of the participant agreement. Never edited. */
@Entity
@Table(name = "terms_acceptance", uniqueConstraints = @UniqueConstraint(
        name = "uk_terms_acceptance_student_version", columnNames = {"student_id", "version"}))
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TermsAcceptance {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_id", nullable = false, updatable = false)
    private Student student;

    @Column(name = "version", nullable = false, updatable = false, length = 50)
    private String version;

    /** Exactly as the student typed it. */
    @Column(name = "signed_name", nullable = false, updatable = false, length = 150)
    private String signedName;

    /** The server's clock, not the student's device. */
    @Column(name = "signed_at", nullable = false, updatable = false)
    private Instant signedAt;
}
