package com.shecancode.attendence.registration.Model;

import com.shecancode.attendence.auth.model.AppUser;
import com.shecancode.attendence.registration.Enum.Status;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "student")
@Builder
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class Student {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "student_id")
    private UUID id;

    @Column(name = "student_first_name")
    private String studentFirstName;

    @Column(name = "student_last_name")
    private String studentLastName;

    @Column(name = "email", unique = true)
    private String email;

    @Column(name = "phone_number")
    private String phoneNumber;

    @Column(name = "home_address")
    private String homeAddress;

    @Column(name = "current_occupation")
    private String currentOccupation;

    @Enumerated(EnumType.STRING)
    @Column(name = "student_status")
    private Status status;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cohort_id")
    private Cohort cohort;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "program_id")
    private Program program;

    // Every student is in exactly one group of their cohort and one track of that group.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "group_id")
    private CohortGroup group;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "track_id")
    private CohortTrack track;

    // Enrolment window: attendance and stipend only count days from enrolledOn to leftOn.
    /** The groups they were in before the current one, so each group's days count only while they were in it. */
    @ElementCollection
    @CollectionTable(name = "student_group_move", joinColumns = @JoinColumn(name = "student_id"))
    @Builder.Default
    private List<GroupMove> groupMoves = new ArrayList<>();

    @Column(name = "enrolled_on")
    private LocalDate enrolledOn;

    // Set when the student drops out; null while enrolled.
    @Column(name = "left_on")
    private LocalDate leftOn;

    // Increases on every status change; lets the stipend service ignore stale status events.
    @Column(name = "status_version", nullable = false)
    private int statusVersion;

    // The login account backing this student. Created (disabled) when the admin
    // adds the student and activated by the student via an email token.
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    private AppUser user;

    // Soft delete: set when an admin deletes the student; history is kept.
    @Column(name = "deleted_at")
    private Instant deletedAt;

    /** Puts the student in a group, remembering the one they leave. */
    public void moveToGroup(CohortGroup newGroup, LocalDate today) {
        UUID from = group == null ? null : group.getId();
        group = newGroup;
        if (from == null || from.equals(newGroup.getId())) return;
        GroupMove todays = groupMoves.stream().filter(m -> today.equals(m.getMovedOn())).findFirst().orElse(null);
        if (todays == null) {
            groupMoves.add(new GroupMove(from, today));
        } else if (todays.getFromGroupId().equals(newGroup.getId())) {
            // Moved and moved back on the same day: as if it never happened.
            groupMoves.remove(todays);
        }
        // Otherwise a second move today: they were never in the group in between.
    }

    public String getFullName() {
        return studentFirstName + " " + studentLastName;
    }
}
