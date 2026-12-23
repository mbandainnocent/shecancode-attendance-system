package com.shecancode.attendence.registration.dao;

import java.time.Instant;

/** A cohort a trainer is assigned to, and since when. */
public record TrainerCohortResponse(Instant assignedAt, CohortResponseDao cohort) {}
