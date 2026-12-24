package com.shecancode.attendence.registration.Event;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import com.shecancode.attendence.registration.Model.GroupMove;

/**
 * Emitted when an administrator creates a student enrolment, and again whenever data the
 * stipend service keeps about the student changes (name, group/track, cohort dates or
 * stipend settings). The stipend service treats it as an upsert.
 * <p>
 * Version 2 carries everything the stipend service validates (names, cohort dates,
 * stipend amount and currency) plus the group, track and enrolment window.
 */
@Builder
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class StudentRegisteredEvent {
    public static final int CURRENT_VERSION = 2;

    private int version;
    private UUID eventId;
    private UUID studentId;
    // Null until the student completes their profile.
    private String firstName;
    private String lastName;
    private UUID programId;
    private UUID cohortId;
    private Instant registeredAt;
    // Start of the day in the business time zone (kept as instants for compatibility).
    private Instant cohortStartDate;
    private Instant cohortEndDate;
    private Instant registrationDate;
    private Boolean stipendEligible;
    private BigDecimal monthlyStipendAmount;
    private String stipendCurrency;
    private UUID groupId;
    private String groupName;
    // Groups they were in before, oldest first; empty for a student who never moved.
    private List<GroupMove> groupMoves;
    private UUID trackId;
    private String trackName;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
    private LocalDate enrolledOn;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
    private LocalDate leftOn;
    private Instant timestamp;
}
