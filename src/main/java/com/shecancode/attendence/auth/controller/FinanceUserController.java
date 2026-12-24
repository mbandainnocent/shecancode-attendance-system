package com.shecancode.attendence.auth.controller;

import com.shecancode.attendence.auth.dto.FinanceInviteRequest;
import com.shecancode.attendence.auth.dto.InvitedAccountResponse;
import com.shecancode.attendence.auth.service.FinanceUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/finance-users")
@RequiredArgsConstructor
@Tag(name = "Finance users", description = "Finance user invitation (ADMIN only)")
public class FinanceUserController {

    private final FinanceUserService financeUserService;

    @PostMapping
    @Operation(summary = "Invite a finance user (ADMIN only)",
            description = "Creates a disabled FINANCE account and emails an activation link. The user sets " +
                    "their own password on activation. Finance users can view programs, cohorts, students and " +
                    "attendance, but cannot record attendance or add students.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Finance user invited. The account always exists; "
                    + "invitationEmailSent is false when the email could not be sent (resend via /api/v1/auth/resend-activation)"),
            @ApiResponse(responseCode = "400", description = "Validation failed", content = @Content),
            @ApiResponse(responseCode = "401", description = "Missing or invalid JWT", content = @Content),
            @ApiResponse(responseCode = "403", description = "Caller is not an ADMIN", content = @Content),
            @ApiResponse(responseCode = "409", description = "A user with this email already exists", content = @Content)
    })
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<InvitedAccountResponse> inviteFinanceUser(@Valid @RequestBody FinanceInviteRequest request) {
        return new ResponseEntity<>(financeUserService.inviteFinanceUser(request), HttpStatus.CREATED);
    }
}
