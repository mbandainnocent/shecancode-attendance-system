package com.shecancode.attendence.registration.dao;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.shecancode.attendence.registration.Enum.Status;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDate;
import java.util.UUID;

@Builder
@Data
public class StudentResponseDao {

    private UUID studentId;
    /** The login account, which is what /users/{userId} is addressed by. */
    private UUID userId;
    private com.shecancode.attendence.auth.model.AccountStatus accountStatus;
    /** Whether the student has completed onboarding (saved their profile). */
    private boolean onboardingCompleted;
    private String bio;

    private String studentFirstName;

    private String studentLastName;

    private String phoneNumber;

    private String email;

    private String homeAddress;

    private String programName;

    private Status status;

    private String currentOccupation;

    private LocalDate programStartedDate;

    private LocalDate estimateGraduationDate;

    private int daysRemainingToGraduate;

    private String cohortNumber;

    private UUID cohortId;

    private UUID programId;

    private UUID groupId;

    private String groupName;

    private UUID trackId;

    private String trackName;

    private LocalDate enrolledOn;

    private LocalDate leftOn;

    // Profile photo (uploaded with PUT /api/v1/users/me/profile-picture); null when none.
    private String profilePictureUrl;

    // When the login account was created (null for accounts created before this was recorded).
    private java.time.Instant accountCreatedAt;

    // Only on enrolment (POST /api/v1/students): false when the invitation email could not be sent.
    // The student exists either way; resend with POST /api/v1/auth/resend-activation.
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Boolean invitationEmailSent;

    // Only filled on single-student views (my profile, student detail); omitted in lists.
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private StudentProfileResponse profile;
    /** The participant agreement they signed last. Only on single-student views; null until signed. */
    private TermsAcceptanceResponse agreement;
}
