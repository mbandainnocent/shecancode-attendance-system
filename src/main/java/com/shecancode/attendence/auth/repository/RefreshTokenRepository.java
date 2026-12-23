package com.shecancode.attendence.auth.repository;

import com.shecancode.attendence.auth.model.RefreshToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {

    Optional<RefreshToken> findByToken(String token);

    /** Revokes every still-active token of a login session (the token itself when it predates families). */
    @Modifying
    @Query("update RefreshToken t set t.revokedAt = :now where t.revokedAt is null "
            + "and (t.familyId = :family or t.id = :family)")
    int revokeFamily(@Param("family") UUID family, @Param("now") Instant now);

    /** Revokes every still-active token of a user: signs them out everywhere. */
    @Modifying
    @Query("update RefreshToken t set t.revokedAt = :now where t.revokedAt is null and t.user.id = :userId")
    int revokeAllForUser(@Param("userId") UUID userId, @Param("now") Instant now);
}
