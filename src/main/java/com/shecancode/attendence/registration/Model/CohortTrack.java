package com.shecancode.attendence.registration.Model;

import jakarta.persistence.*;
import lombok.*;

import java.util.UUID;

/** A track inside a group (e.g. Frontend, Backend). For organisation and reporting only. */
@Entity
@Table(name = "cohort_track", uniqueConstraints = @UniqueConstraint(
        name = "uk_cohort_track_name", columnNames = {"group_id", "name"}))
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CohortTrack {

    public static final String DEFAULT_NAME = "General";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "track_id")
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "group_id", nullable = false)
    private CohortGroup group;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;
}
