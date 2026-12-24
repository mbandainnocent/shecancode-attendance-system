package com.shecancode.attendence.registration.service;

import com.shecancode.attendence.registration.Model.Student;
import com.shecancode.attendence.registration.Model.TermsAcceptance;
import com.shecancode.attendence.registration.Repository.StudentRepository;
import com.shecancode.attendence.registration.Repository.TermsAcceptanceRepository;
import com.shecancode.attendence.registration.dao.AcceptTermsRequest;
import com.shecancode.attendence.registration.dao.TermsAcceptanceResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TermsServiceTest {

    @Mock private TermsAcceptanceRepository repository;
    @Mock private StudentRepository students;
    @InjectMocks private TermsService service;

    @Test
    void theSignatureIsStoredWithTheServersTimeAndTheFirstOneIsKept() {
        Student student = Student.builder().id(UUID.randomUUID()).build();
        when(students.findByUser_UsernameAndDeletedAtIsNull("a@example.com")).thenReturn(Optional.of(student));
        when(repository.save(any(TermsAcceptance.class))).thenAnswer(inv -> inv.getArgument(0));

        TermsAcceptanceResponse signed = service.accept("a@example.com", new AcceptTermsRequest("Aline Keza", "v1"));
        assertEquals("Aline Keza", signed.signedName());
        assertNotNull(signed.signedAt());

        TermsAcceptance first = TermsAcceptance.builder().version("v1").signedName("Aline Keza")
                .signedAt(Instant.parse("2026-01-01T00:00:00Z")).build();
        when(repository.findByStudent_IdAndVersion(student.getId(), "v1")).thenReturn(Optional.of(first));
        assertEquals(first.getSignedAt(),
                service.accept("a@example.com", new AcceptTermsRequest("Someone Else", "v1")).signedAt());
        verify(repository, times(1)).save(any());
    }
}
