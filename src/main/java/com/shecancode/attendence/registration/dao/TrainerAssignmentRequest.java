package com.shecancode.attendence.registration.dao;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.UUID;

@Data
public class TrainerAssignmentRequest {
    @NotNull
    private UUID trainerId;
}
