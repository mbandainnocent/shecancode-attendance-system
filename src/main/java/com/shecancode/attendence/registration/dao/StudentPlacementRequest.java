package com.shecancode.attendence.registration.dao;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Moves a student to a group and a track of that group (both in the student's cohort).")
public class StudentPlacementRequest {

    @NotNull(message = "groupId is required")
    private UUID groupId;

    @Schema(description = "Optional when the group has only one track.")
    private UUID trackId;
}
