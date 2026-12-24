package com.shecancode.attendence.registration.Model;

import jakarta.persistence.*;
import lombok.*;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A group of a cohort (A, B, C...). All tracks of a group meet on the same days, so
 * class days are decided per group. A cohort created without groups gets one
 * default group, which keeps every cohort on the same model.
 */
@Entity
@Table(name = "cohort_group", uniqueConstraints = @UniqueConstraint(
        name = "uk_cohort_group_name", columnNames = {"cohort_id", "name"}))
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CohortGroup {

    public static final String DEFAULT_NAME = "Default";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "group_id")
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "cohort_id", nullable = false)
    private Cohort cohort;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @OneToMany(mappedBy = "group", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder ASC")
    @Builder.Default
    private List<CohortTrack> tracks = new ArrayList<>();

    public void addTrack(CohortTrack track) {
        track.setGroup(this);
        track.setSortOrder(tracks.size());
        tracks.add(track);
    }
}
