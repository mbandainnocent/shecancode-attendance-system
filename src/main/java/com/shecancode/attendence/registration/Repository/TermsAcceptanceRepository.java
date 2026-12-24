package com.shecancode.attendence.registration.Repository;

import com.shecancode.attendence.registration.Model.TermsAcceptance;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface TermsAcceptanceRepository extends JpaRepository<TermsAcceptance, UUID> {

    Optional<TermsAcceptance> findByStudent_IdAndVersion(UUID studentId, String version);

    /** The latest agreement the student signed. */
    Optional<TermsAcceptance> findFirstByStudent_IdOrderBySignedAtDesc(UUID studentId);
}
