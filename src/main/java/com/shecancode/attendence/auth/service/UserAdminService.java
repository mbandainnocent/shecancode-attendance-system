package com.shecancode.attendence.auth.service;

import com.shecancode.attendence.auth.dto.UpdateUserRequest;
import com.shecancode.attendence.auth.dto.UserProfileResponse;
import com.shecancode.attendence.auth.model.AccountStatus;
import com.shecancode.attendence.auth.model.AppUser;
import com.shecancode.attendence.auth.model.Role;
import com.shecancode.attendence.auth.repository.UserRepository;
import com.shecancode.attendence.auth.util.EmailUtils;
import com.shecancode.attendence.registration.Exception.EmailAlreadyExistException;
import com.shecancode.attendence.registration.Exception.FieldValidationException;
import com.shecancode.attendence.registration.Exception.ResourceNotFoundException;
import com.shecancode.attendence.registration.Model.Student;
import com.shecancode.attendence.registration.Repository.StudentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/** Admin changes to any account: admin, trainer (facilitator), finance (accountant) or student. */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserAdminService {

    private final UserRepository userRepository;
    private final StudentRepository studentRepository;
    private final RefreshTokenService refreshTokenService;
    private final ActivationService activationService;

    @Transactional
    public UserProfileResponse update(UUID userId, UpdateUserRequest request, String adminUsername) {
        AppUser user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));
        boolean self = user.getUsername().equals(adminUsername);
        Student student = user.getRole() == Role.STUDENT
                ? studentRepository.findByEmail(user.getUsername()).orElse(null) : null;

        if (request.fullName() != null) {
            changeName(user, request.fullName().strip());
        }
        if (request.bio() != null) {
            user.setBio(request.bio().isBlank() ? null : request.bio().strip());
        }
        if (request.enabled() != null && request.enabled() != user.isEnabled()) {
            changeAccess(user, student, request.enabled(), self);
        }
        Boolean invitationEmailSent = null;
        if (request.email() != null) {
            String email = EmailUtils.normalize(request.email());
            if (!email.equals(user.getUsername())) {
                invitationEmailSent = changeEmail(user, student, email, self);
            }
        }

        log.info("Account [{}] updated by admin [{}]", userId, adminUsername);
        UserProfileResponse response = UserProfileService.toResponse(userRepository.save(user));
        response.setInvitationEmailSent(invitationEmailSent);
        return response;
    }

    private static void changeName(AppUser user, String fullName) {
        if (fullName.equals(user.getFullName())) return;
        if (user.getRole() == Role.STUDENT) {
            throw new FieldValidationException("fullName", "Edit a student's name on their student record");
        }
        if (fullName.length() < 2) {
            throw new FieldValidationException("fullName", "Full name must be 2 to 150 characters");
        }
        user.setFullName(fullName);
    }

    private void changeAccess(AppUser user, Student student, boolean enabled, boolean self) {
        if (!enabled) {
            if (self) {
                throw new FieldValidationException("enabled", "You cannot deactivate your own account");
            }
            user.setEnabled(false);
            refreshTokenService.revokeAll(user);
            return;
        }
        // Without a password nobody could sign in: the person has to accept the invitation first.
        if (user.getPassword() == null || user.getAccountStatus() == AccountStatus.INVITED) {
            throw new FieldValidationException("enabled",
                    "This person has not accepted their invitation yet; resend the invitation instead");
        }
        if (user.getRole() == Role.STUDENT && (student == null || student.getDeletedAt() != null)) {
            throw new FieldValidationException("enabled", "This student was deleted");
        }
        user.setEnabled(true);
    }

    /** @return whether a new invitation was emailed, or null when none was needed */
    private Boolean changeEmail(AppUser user, Student student, String email, boolean self) {
        if (self) {
            // The admin's own token names the old address: they would be locked out mid-request.
            throw new FieldValidationException("email", "Ask another admin to change your own email");
        }
        if (email.isBlank()) {
            throw new FieldValidationException("email", "Enter a valid email address");
        }
        if (userRepository.existsByUsername(email) || studentRepository.existsByEmail(email)) {
            throw new EmailAlreadyExistException("A user with this email already exists.");
        }
        user.setUsername(email);
        if (student != null) {
            // A student is looked up by the email they sign in with: both must change together.
            student.setEmail(email);
            studentRepository.save(student);
        }
        refreshTokenService.revokeAll(user);
        if (user.getAccountStatus() != AccountStatus.INVITED) {
            return null;
        }
        // The invitation went to the old address: replace it, so that link stops working.
        return switch (user.getRole()) {
            case STUDENT -> student != null && student.getDeletedAt() == null
                    ? activationService.sendStudentInvitation(user, student) : null;
            case FINANCE -> activationService.sendFinanceInvitation(user);
            default -> activationService.sendTrainerInvitation(user);
        };
    }
}
