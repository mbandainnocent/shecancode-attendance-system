package com.shecancode.attendence.auth.controller;

import com.shecancode.attendence.registration.dao.PageResponse;
import com.shecancode.attendence.auth.model.Role;
import org.springframework.web.bind.annotation.RequestParam;
import com.shecancode.attendence.auth.dto.UpdateBioRequest;
import com.shecancode.attendence.auth.dto.UserProfileResponse;
import com.shecancode.attendence.auth.dto.UpdateUserRequest;
import com.shecancode.attendence.auth.service.UserAdminService;
import com.shecancode.attendence.auth.service.UserProfileService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
@Tag(name = "User Profile", description = "Bio and profile picture for every user")
public class UserProfileController {

    private final UserProfileService profileService;
    private final UserAdminService userAdminService;

    @GetMapping
    @Operation(summary = "List user accounts (ADMIN only)",
            description = "Every account (admins, trainers, finance, students), newest first, paged. Filter by role, "
                    + "and search email or full name (case-insensitive). `enabled` is false until the invitation is "
                    + "accepted; `createdAt` is null for accounts created before it was recorded.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Page of users returned"),
            @ApiResponse(responseCode = "400", description = "Invalid page, size or role", content = @Content),
            @ApiResponse(responseCode = "401", description = "Missing or invalid JWT", content = @Content),
            @ApiResponse(responseCode = "403", description = "Caller is not an ADMIN", content = @Content)
    })
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<PageResponse<UserProfileResponse>> listUsers(
            @RequestParam(required = false)
            Role role,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(profileService.listUsers(role, search, page, size));
    }

    @GetMapping("/me")
    @Operation(summary = "Get my bio and profile picture",
            description = "Available to every authenticated user (ADMIN, TRAINER, STUDENT).")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Profile returned"),
            @ApiResponse(responseCode = "401", description = "Missing or invalid JWT", content = @Content)
    })
    public ResponseEntity<UserProfileResponse> getMe(Authentication authentication) {
        return ResponseEntity.ok(profileService.getProfile(authentication.getName()));
    }

    @PatchMapping("/me/bio")
    @Operation(summary = "Update my bio",
            description = "Sets the authenticated user's bio (max 500 characters). A null or blank bio clears it.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Bio updated"),
            @ApiResponse(responseCode = "400", description = "Bio too long", content = @Content),
            @ApiResponse(responseCode = "401", description = "Missing or invalid JWT", content = @Content)
    })
    public ResponseEntity<UserProfileResponse> updateBio(Authentication authentication,
                                                         @Valid @RequestBody UpdateBioRequest request) {
        return ResponseEntity.ok(profileService.updateBio(authentication.getName(), request.getBio()));
    }

    @PutMapping(value = "/me/profile-picture", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Upload or replace my profile picture",
            description = "Multipart upload in the `file` part. JPEG, PNG or WEBP, max 5 MB. Stored on Cloudinary " +
                    "and cropped to a 400x400 face-centred square; replaces any previous picture.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Picture uploaded; profile returned with the new URL"),
            @ApiResponse(responseCode = "400", description = "Missing file, unsupported type, or too large", content = @Content),
            @ApiResponse(responseCode = "401", description = "Missing or invalid JWT", content = @Content),
            @ApiResponse(responseCode = "413", description = "Upload exceeds the server's size limit", content = @Content),
            @ApiResponse(responseCode = "502", description = "Image storage provider failed", content = @Content)
    })
    public ResponseEntity<UserProfileResponse> uploadProfilePicture(Authentication authentication,
                                                                    @RequestPart("file") MultipartFile file) {
        return ResponseEntity.ok(profileService.uploadProfilePicture(authentication.getName(), file));
    }

    @DeleteMapping("/me/profile-picture")
    @Operation(summary = "Remove my profile picture")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Picture removed"),
            @ApiResponse(responseCode = "401", description = "Missing or invalid JWT", content = @Content)
    })
    public ResponseEntity<UserProfileResponse> deleteProfilePicture(Authentication authentication) {
        return ResponseEntity.ok(profileService.deleteProfilePicture(authentication.getName()));
    }

    @PatchMapping("/{userId}")
    @Operation(summary = "Edit any account (ADMIN only)",
            description = "Admins, trainers, finance users and students. Only the fields sent are changed. A new email "
                    + "signs the person out everywhere, and re-sends the invitation when they had not accepted it. "
                    + "`enabled: false` blocks sign-in immediately; `true` restores it. The role cannot be changed.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Account updated"),
            @ApiResponse(responseCode = "400", description = "Invalid field (see fieldErrors)", content = @Content),
            @ApiResponse(responseCode = "401", description = "Missing or invalid JWT", content = @Content),
            @ApiResponse(responseCode = "403", description = "Caller is not an ADMIN", content = @Content),
            @ApiResponse(responseCode = "404", description = "User not found", content = @Content),
            @ApiResponse(responseCode = "409", description = "Email already used", content = @Content)
    })
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<UserProfileResponse> updateUser(@PathVariable UUID userId,
                                                          @Valid @RequestBody UpdateUserRequest request,
                                                          Authentication authentication) {
        return ResponseEntity.ok(userAdminService.update(userId, request, authentication.getName()));
    }

    @GetMapping("/{userId}/profile")
    @Operation(summary = "Get any user's bio and profile picture (ADMIN only)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Profile returned"),
            @ApiResponse(responseCode = "401", description = "Missing or invalid JWT", content = @Content),
            @ApiResponse(responseCode = "403", description = "Caller is not an ADMIN", content = @Content),
            @ApiResponse(responseCode = "404", description = "User not found", content = @Content)
    })
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<UserProfileResponse> getUserProfile(@PathVariable UUID userId) {
        return ResponseEntity.ok(profileService.getProfile(userId));
    }
}
