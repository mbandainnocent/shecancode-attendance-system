package com.shecancode.attendence.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;

/** Admin edit of an account. A field left out (or null) is not changed. */
@Schema(description = "Admin edit of an account; fields left out are not changed")
public record UpdateUserRequest(
        @Size(min = 2, max = 150, message = "Full name must be 2 to 150 characters")
        @Schema(example = "Jane Umutoni", description = "Not for students: their name is edited on the student record")
        String fullName,
        @Email(message = "Enter a valid email address")
        @Size(max = 255)
        @Schema(example = "jane@example.com", description = "Login email. Changing it signs the person out everywhere")
        String email,
        @Size(max = 500, message = "Bio must be at most 500 characters")
        @Schema(description = "Blank clears it")
        String bio,
        @Schema(description = "false blocks sign-in and ends every session; true restores access")
        Boolean enabled) {}
