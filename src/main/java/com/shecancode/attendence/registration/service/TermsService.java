package com.shecancode.attendence.registration.service;

import com.shecancode.attendence.registration.Exception.StudentNotFoundException;
import com.shecancode.attendence.registration.Model.Student;
import com.shecancode.attendence.registration.Model.TermsAcceptance;
import com.shecancode.attendence.registration.Repository.StudentRepository;
import com.shecancode.attendence.registration.Repository.TermsAcceptanceRepository;
import com.shecancode.attendence.registration.dao.AcceptTermsRequest;
import com.shecancode.attendence.registration.dao.TermsAcceptanceResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

/** The participant agreement: who signed which version, and when. */
@Slf4j
@Service
@RequiredArgsConstructor
public class TermsService {

    private final TermsAcceptanceRepository repository;
    private final StudentRepository studentRepository;

    /** Signing the same version twice keeps the first signature. */
    @Transactional
    public TermsAcceptanceResponse accept(String username, AcceptTermsRequest request) {
        Student student = studentRepository.findByUser_UsernameAndDeletedAtIsNull(username)
                .orElseThrow(() -> new StudentNotFoundException("No student record for this account"));
        String version = request.version().strip();
        TermsAcceptance signed = repository.findByStudent_IdAndVersion(student.getId(), version)
                .orElseGet(() -> {
                    log.info("Student {} signed agreement version {}", student.getId(), version);
                    return repository.save(TermsAcceptance.builder()
                            .student(student).version(version)
                            .signedName(request.signedName().strip()).signedAt(Instant.now()).build());
                });
        return TermsAcceptanceResponse.of(signed);
    }

    /** Null until the student has signed. */
    @Transactional(readOnly = true)
    public TermsAcceptanceResponse latest(UUID studentId) {
        return repository.findFirstByStudent_IdOrderBySignedAtDesc(studentId)
                .map(TermsAcceptanceResponse::of).orElse(null);
    }
}
