package com.shecancode.attendence.registration.controller;

import com.shecancode.attendence.registration.dao.TrainerAssignmentRequest;
import com.shecancode.attendence.registration.dao.TrainerAssignmentResponse;
import com.shecancode.attendence.registration.service.TrainerCohortAssignmentService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/cohort/{cohortId}/trainers")
public class CohortTrainerController {
    private final TrainerCohortAssignmentService service;

    public CohortTrainerController(TrainerCohortAssignmentService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public List<TrainerAssignmentResponse> list(@PathVariable UUID cohortId) {
        return service.list(cohortId);
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public List<TrainerAssignmentResponse> assign(@PathVariable UUID cohortId,
                                                   @Valid @RequestBody TrainerAssignmentRequest request) {
        return service.assign(cohortId, request.getTrainerId());
    }

    @DeleteMapping("/{trainerId}")
    @PreAuthorize("hasRole('ADMIN')")
    public List<TrainerAssignmentResponse> revoke(@PathVariable UUID cohortId, @PathVariable UUID trainerId) {
        return service.revoke(cohortId, trainerId);
    }
}
