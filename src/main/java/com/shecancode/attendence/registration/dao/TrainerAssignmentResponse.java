package com.shecancode.attendence.registration.dao;

import java.time.Instant;
import java.util.UUID;

public record TrainerAssignmentResponse(UUID trainerId, String fullName, String email, Instant assignedAt) { }
