package com.shecancode.attendence.auth.controller;

import com.shecancode.attendence.auth.dto.InvitedAccountResponse;
import com.shecancode.attendence.auth.dto.TrainerInviteRequest;
import com.shecancode.attendence.auth.service.TrainerService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import com.shecancode.attendence.auth.model.AppUser;
import com.shecancode.attendence.registration.dao.TrainerCohortResponse;
import com.shecancode.attendence.registration.service.TrainerCohortAssignmentService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/trainers")
@RequiredArgsConstructor
@Tag(name = "Trainers", description = "Trainer invitation (ADMIN only)")
public class TrainerController {

    private final TrainerService trainerService;
    private final TrainerCohortAssignmentService assignmentService;

    @PostMapping
    @Operation(summary = "Invite a trainer (ADMIN only)",
            description = "Creates a disabled TRAINER account and emails an activation link. The trainer sets " +
                    "their own password on activation.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Trainer invited. The account always exists; "
                    + "invitationEmailSent is false when the email could not be sent (resend via /api/v1/auth/resend-activation)"),
            @ApiResponse(responseCode = "400", description = "Validation failed", content = @Content),
            @ApiResponse(responseCode = "401", description = "Missing or invalid JWT", content = @Content),
            @ApiResponse(responseCode = "403", description = "Caller is not an ADMIN", content = @Content),
            @ApiResponse(responseCode = "409", description = "A user with this email already exists", content = @Content)
    })
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<InvitedAccountResponse> inviteTrainer(@Valid @RequestBody TrainerInviteRequest request) {
        return new ResponseEntity<>(trainerService.inviteTrainer(request), HttpStatus.CREATED);
    }

    @GetMapping("/me/cohorts")
    @Operation(summary = "The cohorts I am assigned to (TRAINER only)",
            description = "With programme, dates, groups, tracks and number of active participants, newest cohort first. "
                    + "Empty when nothing is assigned yet.")
    @PreAuthorize("hasRole('TRAINER')")
    public List<TrainerCohortResponse> myCohorts(@AuthenticationPrincipal AppUser caller) {
        return assignmentService.cohortsOf(caller.getId());
    }

    @GetMapping("/{trainerId}/cohorts")
    @Operation(summary = "The cohorts a trainer is assigned to (ADMIN only)")
    @PreAuthorize("hasRole('ADMIN')")
    public List<TrainerCohortResponse> cohorts(@PathVariable UUID trainerId) {
        return assignmentService.cohortsOf(trainerId);
    }
}
