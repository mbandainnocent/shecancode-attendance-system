package com.shecancode.attendence.auth.dto;

import com.shecancode.attendence.auth.model.AccountStatus;
import com.shecancode.attendence.auth.model.Role;
import lombok.Builder;
import lombok.Data;

import java.util.UUID;

@Data
@Builder
public class UserProfileResponse {
    private UUID userId;
    private String email;
    private String fullName;
    private Role role;
    private AccountStatus accountStatus;
    private String bio;
    // Null when the user has not uploaded a picture.
    private String profilePictureUrl;
    // When the account was created; null for accounts created before this was recorded.
    private java.time.Instant createdAt;
    // False until the invitation has been accepted (account activated).
    private boolean enabled;
    /** True once nothing is left to fill in: a student's profile is saved, or staff accepted their invitation. */
    private boolean onboardingCompleted;
    /** Only when an admin changed the email of somebody still invited: whether the new invitation went out. */
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    private Boolean invitationEmailSent;
}
