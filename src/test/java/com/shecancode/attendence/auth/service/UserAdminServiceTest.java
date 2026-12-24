package com.shecancode.attendence.auth.service;

import com.shecancode.attendence.auth.dto.UpdateUserRequest;
import com.shecancode.attendence.auth.dto.UserProfileResponse;
import com.shecancode.attendence.auth.model.AccountStatus;
import com.shecancode.attendence.auth.model.AppUser;
import com.shecancode.attendence.auth.model.Role;
import com.shecancode.attendence.auth.repository.UserRepository;
import com.shecancode.attendence.registration.Exception.EmailAlreadyExistException;
import com.shecancode.attendence.registration.Exception.FieldValidationException;
import com.shecancode.attendence.registration.Model.Student;
import com.shecancode.attendence.registration.Repository.StudentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserAdminServiceTest {

    private static final String ADMIN = "admin@example.com";

    @Mock private UserRepository users;
    @Mock private StudentRepository students;
    @Mock private RefreshTokenService refreshTokens;
    @Mock private ActivationService activation;
    @InjectMocks private UserAdminService service;

    @BeforeEach
    void setUp() {
        lenient().when(users.save(any(AppUser.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private AppUser account(Role role, AccountStatus status) {
        AppUser user = AppUser.builder().id(UUID.randomUUID()).username("old@example.com").fullName("Old Name")
                .password(status == AccountStatus.INVITED ? null : "hash").role(role)
                .enabled(status != AccountStatus.INVITED).accountStatus(status).build();
        when(users.findById(user.getId())).thenReturn(Optional.of(user));
        return user;
    }

    private UserProfileResponse update(AppUser user, String name, String email, String bio, Boolean enabled) {
        return service.update(user.getId(), new UpdateUserRequest(name, email, bio, enabled), ADMIN);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ADMIN", "TRAINER", "FINANCE"})
    void everyStaffRoleCanBeEdited(Role role) {
        AppUser user = account(role, AccountStatus.ACTIVE);

        UserProfileResponse res = update(user, " Jane Umutoni ", "New@Example.com", "Hello", null);

        assertEquals("Jane Umutoni", res.getFullName());
        assertEquals("new@example.com", res.getEmail());
        assertEquals("Hello", res.getBio());
        assertTrue(res.isOnboardingCompleted());
        assertNull(res.getInvitationEmailSent());
        verify(refreshTokens).revokeAll(user);
    }

    @Test
    void fieldsLeftOutAreNotChanged() {
        AppUser user = account(Role.FINANCE, AccountStatus.ACTIVE);
        user.setBio("Kept");

        UserProfileResponse res = update(user, null, null, null, null);

        assertEquals("Old Name", res.getFullName());
        assertEquals("Kept", res.getBio());
        assertTrue(res.isEnabled());
        verifyNoInteractions(refreshTokens, activation);
    }

    @Test
    void aStudentsEmailChangesOnBothRecordsButNotTheirName() {
        AppUser user = account(Role.STUDENT, AccountStatus.PROFILE_COMPLETE);
        Student student = Student.builder().email("old@example.com").build();
        when(students.findByEmail("old@example.com")).thenReturn(Optional.of(student));

        update(user, null, "new@example.com", null, null);

        assertEquals("new@example.com", user.getUsername());
        assertEquals("new@example.com", student.getEmail());
        when(students.findByEmail("new@example.com")).thenReturn(Optional.of(student));
        assertThrows(FieldValidationException.class, () -> update(user, "Other Name", null, null, null));
    }

    @Test
    void anEmailInUseIsRefused() {
        AppUser user = account(Role.TRAINER, AccountStatus.ACTIVE);
        when(users.existsByUsername("taken@example.com")).thenReturn(true);

        assertThrows(EmailAlreadyExistException.class, () -> update(user, null, "taken@example.com", null, null));
        assertEquals("old@example.com", user.getUsername());
    }

    @Test
    void anInvitedPersonsNewEmailGetsANewInvitation() {
        AppUser user = account(Role.TRAINER, AccountStatus.INVITED);
        when(activation.sendTrainerInvitation(user)).thenReturn(true);

        assertEquals(true, update(user, null, "new@example.com", null, null).getInvitationEmailSent());
        // Nobody can switch on an account that has no password yet.
        assertThrows(FieldValidationException.class, () -> update(user, null, null, null, true));
    }

    @Test
    void deactivatingEndsEverySessionAndCanBeUndone() {
        AppUser user = account(Role.FINANCE, AccountStatus.ACTIVE);

        assertFalse(update(user, null, null, null, false).isEnabled());
        verify(refreshTokens).revokeAll(user);
        assertTrue(update(user, null, null, null, true).isEnabled());
    }

    @Test
    void anAdminCannotLockThemselvesOut() {
        AppUser user = account(Role.ADMIN, AccountStatus.ACTIVE);
        user.setUsername(ADMIN);

        assertThrows(FieldValidationException.class, () -> update(user, null, null, null, false));
        assertThrows(FieldValidationException.class, () -> update(user, null, "new@example.com", null, null));
        assertEquals("New Name", update(user, "New Name", null, null, null).getFullName());
    }
}
