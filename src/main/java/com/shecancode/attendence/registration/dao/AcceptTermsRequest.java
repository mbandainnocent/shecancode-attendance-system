package com.shecancode.attendence.registration.dao;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AcceptTermsRequest(
        @NotBlank(message = "Type your full name to sign")
        @Size(min = 2, max = 150)
        @Schema(example = "Aline Keza", description = "Stored exactly as typed")
        String signedName,
        @NotBlank(message = "version is required")
        @Size(max = 50)
        @Schema(example = "2026-11", description = "Version of the agreement the student was shown")
        String version) {}
