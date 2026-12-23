package com.shecancode.attendence.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
@Schema(description = "Set a new password with the one-time token from the reset email")
public class ResetPasswordRequest {

    @NotBlank(message = "Reset token is required")
    @Schema(description = "One-time token from the password reset email link")
    private String token;

    @NotBlank(message = "Password is required")
    @Size(min = 8, message = "Password must be at least 8 characters")
    @Schema(example = "N3wP@ssw0rd", description = "Raw password; stored BCrypt-hashed")
    private String password;

    @NotBlank(message = "Password confirmation is required")
    @Schema(example = "N3wP@ssw0rd", description = "Must match password")
    private String confirmPassword;
}
