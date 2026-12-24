package com.shecancode.attendence.auth.controller;

import com.shecancode.attendence.auth.dto.ActivateAccountRequest;
import com.shecancode.attendence.auth.dto.AuthResponse;
import com.shecancode.attendence.auth.dto.LoginRequest;
import com.shecancode.attendence.auth.dto.RefreshTokenRequest;
import com.shecancode.attendence.auth.dto.ForgotPasswordRequest;
import com.shecancode.attendence.auth.dto.RegisterRequest;
import com.shecancode.attendence.auth.dto.ResendActivationRequest;
import com.shecancode.attendence.auth.dto.ResetPasswordRequest;
import com.shecancode.attendence.auth.model.AppUser;
import com.shecancode.attendence.auth.security.RefreshTokenCookies;
import com.shecancode.attendence.auth.service.ActivationService;
import com.shecancode.attendence.auth.service.AuthService;
import com.shecancode.attendence.auth.service.PasswordResetService;
import com.shecancode.attendence.auth.service.RefreshTokenService;
import jakarta.servlet.http.HttpServletRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final ActivationService activationService;
    private final PasswordResetService passwordResetService;
    private final RefreshTokenService refreshTokenService;
    private final RefreshTokenCookies cookies;

    /** Starts or continues a browser session: the refresh token goes into the HttpOnly cookie. */
    private ResponseEntity<AuthResponse> withSessionCookie(HttpStatus status, AuthResponse response) {
        String cookie = cookies.create(response.getRefreshToken());
        if (!cookies.tokenInBody()) {
            response.setRefreshToken(null);
        }
        return ResponseEntity.status(status).header(cookies.headerName(), cookie).body(response);
    }

    // The very first ADMIN must be seeded via data.sql.
    @PostMapping("/register")
    @Operation(tags = {"Authentication"}, summary = "Register a new ADMIN (ADMIN only)",
            description = "Password-based creation of an ADMIN account (bootstrap / adding admins) and returns a JWT. " +
                    "TRAINER and STUDENT accounts are created via the invitation flow (POST /api/v1/trainers and " +
                    "POST /api/v1/students) and are rejected here. Requires an ADMIN bearer token.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "User created; JWT returned"),
            @ApiResponse(responseCode = "400", description = "Validation failed, non-ADMIN role rejected, or email already registered", content = @Content),
            @ApiResponse(responseCode = "401", description = "Missing or invalid JWT", content = @Content),
            @ApiResponse(responseCode = "403", description = "Authenticated caller is not an ADMIN", content = @Content)
    })
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
        return new ResponseEntity<>(authService.register(request), HttpStatus.CREATED);
    }

    @PostMapping("/activate")
    @Operation(tags = {"Authentication"}, summary = "Activate a student account and set a password",
            description = "Public endpoint. A student uses the token from their activation email, together with " +
                    "a password and confirmation, to enable their account. Returns a JWT so they can complete their profile.")
    @SecurityRequirements // public: no bearer lock in Swagger UI
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Account activated; JWT returned"),
            @ApiResponse(responseCode = "400", description = "Passwords mismatch, or token invalid/expired", content = @Content)
    })
    public ResponseEntity<AuthResponse> activate(@Valid @RequestBody ActivateAccountRequest request) {
        return withSessionCookie(HttpStatus.OK, activationService.activate(request));
    }

    @PostMapping("/resend-activation")
    @Operation(tags = {"Authentication"}, summary = "Resend an activation email",
            description = "Public endpoint. Invalidates the previous activation token, issues a new one, and " +
                    "re-sends the invitation email. Rate-limited by a per-account cooldown.")
    @SecurityRequirements // public
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "If the account exists and is not active, a new email was sent"),
            @ApiResponse(responseCode = "400", description = "No pending invitation, or cooldown has not elapsed", content = @Content),
            @ApiResponse(responseCode = "409", description = "Account is already activated", content = @Content),
            @ApiResponse(responseCode = "502", description = "Email could not be sent", content = @Content)
    })
    public ResponseEntity<Void> resendActivation(@Valid @RequestBody ResendActivationRequest request) {
        activationService.resendActivation(request.getEmail());
        return ResponseEntity.ok().build();
    }

    @PostMapping("/login")
    @Operation(tags = {"Authentication"}, summary = "Login and receive a JWT token",
            description = "Public endpoint. Exchanges email/password for a Bearer JWT.")
    @SecurityRequirements // public: no bearer lock in Swagger UI
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Authenticated; JWT returned"),
            @ApiResponse(responseCode = "400", description = "Missing or invalid email, or missing password", content = @Content),
            @ApiResponse(responseCode = "401", description = "Invalid email or password (generic message)", content = @Content),
            @ApiResponse(responseCode = "403", description = "Account is disabled (not yet activated)", content = @Content)
    })
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        return withSessionCookie(HttpStatus.OK, authService.login(request));
    }

    @PostMapping("/refresh")
    @Operation(tags = {"Authentication"}, summary = "Get a new access token using the refresh token",
            description = "Public endpoint. Browsers send the refresh token in the HttpOnly cookie set at login (call "
                    + "with credentials included); other clients may send it in the body. Returns a new access token "
                    + "and rotates the refresh token (new cookie). Each refresh token works once: presenting a spent "
                    + "one ends the whole session (possible theft). Sessions also end when not refreshed within the "
                    + "idle limit, or at the absolute limit after login.")
    @SecurityRequirements // public: no bearer lock in Swagger UI
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "New access token returned; refresh cookie rotated"),
            @ApiResponse(responseCode = "401", description = "Refresh token missing, invalid, expired, already used or "
                    + "revoked, session ended, or the account is disabled: sign in again", content = @Content),
            @ApiResponse(responseCode = "500", description = "Temporary server failure: keep the session and retry",
                    content = @Content)
    })
    public ResponseEntity<AuthResponse> refresh(@RequestBody(required = false) RefreshTokenRequest request,
                                                HttpServletRequest httpRequest) {
        return withSessionCookie(HttpStatus.OK, authService.refresh(refreshTokenFrom(request, httpRequest)));
    }

    @PostMapping("/logout")
    @Operation(tags = {"Authentication"}, summary = "Sign out: revoke this session's refresh token",
            description = "Public endpoint. Revokes the refresh token from the cookie (or body) and every token rotated "
                    + "from the same login, and clears the cookie. The current access token stays valid until it "
                    + "expires (at most 15 minutes by default); the client should drop it. Always 204, even for an "
                    + "unknown or already revoked token.")
    @SecurityRequirements
    @ApiResponses({@ApiResponse(responseCode = "204", description = "Signed out")})
    public ResponseEntity<Void> logout(@RequestBody(required = false) RefreshTokenRequest request,
                                       HttpServletRequest httpRequest) {
        refreshTokenService.revokeSession(refreshTokenFrom(request, httpRequest));
        return ResponseEntity.noContent().header(cookies.headerName(), cookies.clear()).build();
    }

    @PostMapping("/logout-all")
    @Operation(tags = {"Authentication"}, summary = "Sign out everywhere (any signed-in user)",
            description = "Revokes every refresh token of the caller (all devices) and clears this browser's cookie. "
                    + "Requires the access token.")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Every session revoked"),
            @ApiResponse(responseCode = "401", description = "Missing or invalid access token", content = @Content)
    })
    public ResponseEntity<Void> logoutAll(@AuthenticationPrincipal AppUser caller) {
        if (caller == null) {
            throw new AuthenticationCredentialsNotFoundException("Sign in first.");
        }
        refreshTokenService.revokeAll(caller);
        return ResponseEntity.noContent().header(cookies.headerName(), cookies.clear()).build();
    }

    @PostMapping("/forgot-password")
    @Operation(tags = {"Authentication"}, summary = "Email a password reset link",
            description = "Public endpoint. When an active account has this email, a one-time link to "
                    + "<frontend>/reset-password?token=... is emailed (valid 60 minutes by default; asking again "
                    + "replaces it). The answer is always 202, whether or not the account exists.")
    @SecurityRequirements
    @ApiResponses({
            @ApiResponse(responseCode = "202", description = "If the account exists, a reset link is on its way"),
            @ApiResponse(responseCode = "400", description = "Missing or invalid email", content = @Content)
    })
    public ResponseEntity<Void> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        passwordResetService.requestReset(request.getEmail());
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/reset-password")
    @Operation(tags = {"Authentication"}, summary = "Set a new password with a reset link's token",
            description = "Public endpoint. The token works once, only for password resets, and only before it "
                    + "expires. Every session of the account is signed out; sign in with the new password.")
    @SecurityRequirements
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Password changed; all sessions signed out"),
            @ApiResponse(responseCode = "400", description = "Passwords do not match or are too short, or the token is "
                    + "invalid, used or expired", content = @Content)
    })
    public ResponseEntity<Void> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        passwordResetService.resetPassword(request.getToken(), request.getPassword(), request.getConfirmPassword());
        return ResponseEntity.noContent().header(cookies.headerName(), cookies.clear()).build();
    }

    /** The cookie wins; the body is for non-browser clients. */
    private String refreshTokenFrom(RefreshTokenRequest body, HttpServletRequest request) {
        String fromCookie = cookies.read(request);
        if (fromCookie != null) {
            return fromCookie;
        }
        return body == null ? null : body.getRefreshToken();
    }
}
