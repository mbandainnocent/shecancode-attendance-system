package com.shecancode.attendence.registration.controller;

import com.shecancode.attendence.registration.dao.AcceptTermsRequest;
import com.shecancode.attendence.registration.dao.TermsAcceptanceResponse;
import com.shecancode.attendence.registration.service.TermsService;
import com.shecancode.attendence.registration.dao.AdminCreateStudentRequest;
import com.shecancode.attendence.registration.dao.CompleteProfileRequest;
import com.shecancode.attendence.registration.Enum.Status;
import com.shecancode.attendence.registration.dao.PageResponse;
import com.shecancode.attendence.registration.dao.StudentDetailResponse;
import com.shecancode.attendence.registration.dao.StudentResponseDao;
import com.shecancode.attendence.registration.dao.TrainerAssignmentResponse;
import com.shecancode.attendence.registration.service.StudentLifeCycleService;
import com.shecancode.attendence.registration.service.StudentRegistrationService;
import com.shecancode.attendence.registration.service.TrainerCohortAssignmentService;
import com.shecancode.attendence.Attendence.Service.StudentDailyStipendService;
import com.shecancode.attendence.Attendence.dao.StudentDailyStipendResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import com.shecancode.attendence.auth.model.AppUser;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping( "/api/v1/students")
@Slf4j
public class StudentController {
    private final StudentRegistrationService service;
    private final StudentLifeCycleService lifeCycleService;
    private final TrainerCohortAssignmentService trainerAssignments;
    private final StudentDailyStipendService dailyStipendService;
    private final TermsService termsService;

    public StudentController(StudentRegistrationService service, StudentLifeCycleService lifeCycleService,
                             TrainerCohortAssignmentService trainerAssignments,
                             StudentDailyStipendService dailyStipendService,
                             TermsService termsService) {
        this.service = service;
        this.lifeCycleService = lifeCycleService;
        this.trainerAssignments = trainerAssignments;
        this.dailyStipendService = dailyStipendService;
        this.termsService = termsService;
    }

    @PostMapping
    @Operation(tags = {"Students"}, summary = "Invite a student (ADMIN or TRAINER)",
            description = "Creates a PENDING student and a disabled login account from an email, program, " +
                    "cohort and (when the cohort has groups) group, then emails the student an activation link. " +
                    "An admin sets up the program, cohort and groups first: the cohort must exist, belong to " +
                    "the program and be open.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Student invited. The account always exists; "
                    + "invitationEmailSent is false when the email could not be sent (resend via /api/v1/auth/resend-activation)"),
            @ApiResponse(responseCode = "400", description = "Validation failed, cohort does not belong to program, "
                    + "group/track invalid, or enrolledOn outside the cohort's dates", content = @Content),
            @ApiResponse(responseCode = "401", description = "Missing or invalid JWT", content = @Content),
            @ApiResponse(responseCode = "403", description = "Caller is not an ADMIN or TRAINER", content = @Content),
            @ApiResponse(responseCode = "404", description = "Cohort or program not found", content = @Content),
            @ApiResponse(responseCode = "409", description = "A student with this email already exists, or the "
                    + "cohort is closed", content = @Content)
    })
    @PreAuthorize("hasAnyRole('ADMIN','TRAINER')")
    public ResponseEntity<StudentResponseDao> addStudent(@Valid @RequestBody AdminCreateStudentRequest request,
                                                         @AuthenticationPrincipal AppUser caller) {
        requireAssignedCohort(caller, request.getCohortId());
        StudentResponseDao registeredStudent = service.createStudentAccount(request);
        log.info("Student [{}] invited by {} [{}]", registeredStudent.getStudentId(),
                caller == null ? "unknown" : caller.getRole(), caller == null ? "unknown" : caller.getUsername());
        return new ResponseEntity<>(registeredStudent, HttpStatus.CREATED);
    }

    @GetMapping("/me")
    @Operation(tags = {"Students"}, summary = "Get my profile (STUDENT only)",
            description = "Returns the authenticated student's own profile.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Profile returned"),
            @ApiResponse(responseCode = "401", description = "Missing or invalid JWT", content = @Content),
            @ApiResponse(responseCode = "403", description = "Caller is not a STUDENT", content = @Content),
            @ApiResponse(responseCode = "404", description = "No student record for this account", content = @Content)
    })
    @PreAuthorize("hasRole('STUDENT')")
    public ResponseEntity<StudentResponseDao> getMyProfile(Authentication authentication){
        return ResponseEntity.ok(service.getMyProfile(authentication.getName()));
    }

    @GetMapping("/me/mentors")
    @Operation(tags = {"Students"}, summary = "Get my assigned mentors (STUDENT only)",
            description = "Returns the trainers assigned to the authenticated student's cohort. " +
                    "Returns an empty list when the student has no cohort or no assigned mentors.")
    @PreAuthorize("hasRole('STUDENT')")
    public ResponseEntity<List<TrainerAssignmentResponse>> getMyMentors(Authentication authentication) {
        StudentResponseDao profile = service.getMyProfile(authentication.getName());
        List<TrainerAssignmentResponse> mentors = profile.getCohortId() == null
                ? List.of()
                : trainerAssignments.list(profile.getCohortId());
        return ResponseEntity.ok(mentors);
    }

    @GetMapping("/me/stipend/daily")
    @Operation(tags = {"Students"}, summary = "Get my daily stipend estimate (STUDENT only)",
            description = "Returns the configured monthly stipend and an estimated amount per class day. " +
                    "The daily estimate divides the monthly amount by class sessions recorded for the current month " +
                    "through today, so it can change as more sessions are added.")
    @PreAuthorize("hasRole('STUDENT')")
    public ResponseEntity<StudentDailyStipendResponse> getMyDailyStipend(Authentication authentication) {
        return ResponseEntity.ok(dailyStipendService.getDailyStipend(authentication.getName()));
    }

    @PostMapping("/me/terms")
    @Operation(tags = {"Students"}, summary = "Sign the participant agreement (STUDENT only)",
            description = "Stores the typed name, the version signed and the server's time. Signing the same version "
                    + "again returns the first signature. The latest one is `agreement` on GET /students/me and "
                    + "GET /students/{studentId}.")
    @PreAuthorize("hasRole('STUDENT')")
    public TermsAcceptanceResponse acceptTerms(Authentication authentication,
                                               @Valid @RequestBody AcceptTermsRequest request) {
        return termsService.accept(authentication.getName(), request);
    }

    @PutMapping("/me/profile")
    @Operation(tags = {"Students"}, summary = "Complete my profile (STUDENT only)",
            description = "The authenticated student fills in their remaining details after activating. " +
                    "Moves the record from PENDING to ACTIVE.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Profile completed"),
            @ApiResponse(responseCode = "400", description = "Validation failed", content = @Content),
            @ApiResponse(responseCode = "401", description = "Missing or invalid JWT", content = @Content),
            @ApiResponse(responseCode = "403", description = "Caller is not a STUDENT", content = @Content),
            @ApiResponse(responseCode = "404", description = "No student record for this account", content = @Content)
    })
    @PreAuthorize("hasRole('STUDENT')")
    public ResponseEntity<StudentResponseDao> completeMyProfile(Authentication authentication,
                                                               @Valid @RequestBody CompleteProfileRequest request){
        return ResponseEntity.ok(service.completeProfile(authentication.getName(), request));
    }

    @GetMapping()
    @Operation(tags = {"Students"}, summary = "Search students (ADMIN or TRAINER)",
            description = "Paged list ordered by name. All filters are optional; search matches email, first or " +
                    "last name. page starts at 0; size is 1-100.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Page returned"),
            @ApiResponse(responseCode = "400", description = "Invalid page or size", content = @Content),
            @ApiResponse(responseCode = "401", description = "Missing or invalid JWT", content = @Content),
            @ApiResponse(responseCode = "403", description = "Caller is a STUDENT (not permitted)", content = @Content)
    })
    @PreAuthorize("hasAnyRole('ADMIN','TRAINER','FINANCE')")
    public ResponseEntity<PageResponse<StudentResponseDao>> getAllStudents(
            @RequestParam(required = false) UUID programId,
            @RequestParam(required = false) UUID cohortId,
            @RequestParam(required = false) Status status,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal AppUser caller) {
        Set<UUID> allowedCohortIds = null;
        if (caller != null && caller.getRole() == com.shecancode.attendence.auth.model.Role.TRAINER) {
            allowedCohortIds = Set.copyOf(trainerAssignments.cohortIdsForTrainer(caller.getId()));
            if (cohortId != null && !allowedCohortIds.contains(cohortId)) {
                throw new AccessDeniedException("Trainer must be assigned to the requested cohort");
            }
        }
        return ResponseEntity.ok(lifeCycleService.search(
                programId, cohortId, status, search, page, size, allowedCohortIds));
    }

    @GetMapping("/{studentId}")
    @Operation(tags = {"Students"}, summary = "Get one student (ADMIN or TRAINER)",
            description = "The student's profile with their attendance summary in their program.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Student returned"),
            @ApiResponse(responseCode = "401", description = "Missing or invalid JWT", content = @Content),
            @ApiResponse(responseCode = "403", description = "Caller is a STUDENT (not permitted)", content = @Content),
            @ApiResponse(responseCode = "404", description = "Student not found", content = @Content)
    })
    @PreAuthorize("hasAnyRole('ADMIN','TRAINER','FINANCE')")
    public ResponseEntity<StudentDetailResponse> getStudent(@PathVariable UUID studentId,
                                                            @AuthenticationPrincipal AppUser caller) {
        StudentDetailResponse response = lifeCycleService.getStudent(studentId);
        requireAssignedCohort(caller, response.student().getCohortId());
        return ResponseEntity.ok(response);
    }

    private void requireAssignedCohort(AppUser caller, UUID cohortId) {
        if (caller != null && caller.getRole() == com.shecancode.attendence.auth.model.Role.TRAINER
                && (cohortId == null || !trainerAssignments.hasAccess(caller.getId(), cohortId))) {
            throw new AccessDeniedException("Trainer must be assigned to the requested cohort");
        }
    }
}
