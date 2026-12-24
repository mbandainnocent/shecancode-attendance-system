package com.shecancode.attendence.auth.service;

import com.shecancode.attendence.auth.model.AppUser;
import com.shecancode.attendence.auth.model.RefreshToken;
import com.shecancode.attendence.auth.repository.RefreshTokenRepository;
import com.shecancode.attendence.registration.Exception.InvalidRefreshTokenException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

/**
 * Issues, rotates and revokes refresh tokens. Tokens are opaque, random strings stored
 * server-side (not self-contained JWTs) so they can be revoked.
 * <ul>
 *   <li>Single use: each refresh revokes the token presented and issues its successor.</li>
 *   <li>Idle limit: a token expires {@code app.jwt.refresh-token-expiration-ms} after it was
 *       issued, so a session not refreshed for that long ends.</li>
 *   <li>Absolute limit: no session outlives {@code app.jwt.session-absolute-timeout-ms} from
 *       the login that started it, however often it is refreshed.</li>
 *   <li>Reuse detection: presenting a token that was already used (a stolen copy replayed after
 *       the real client refreshed, or vice versa) revokes the whole session (token family).</li>
 * </ul>
 * Failures are {@link InvalidRefreshTokenException} (401); anything else (e.g. the database being
 * down) surfaces as a 5xx, so clients can tell "sign in again" from "try again later".
 */
@Slf4j
@Service
public class RefreshTokenService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final RefreshTokenRepository refreshTokenRepository;
    private final long refreshTokenExpirationMs;
    private final long sessionAbsoluteTimeoutMs;

    public RefreshTokenService(
            RefreshTokenRepository refreshTokenRepository,
            @Value("${app.jwt.refresh-token-expiration-ms}") long refreshTokenExpirationMs,
            @Value("${app.jwt.session-absolute-timeout-ms:604800000}") long sessionAbsoluteTimeoutMs) {
        this.refreshTokenRepository = refreshTokenRepository;
        this.refreshTokenExpirationMs = refreshTokenExpirationMs;
        this.sessionAbsoluteTimeoutMs = sessionAbsoluteTimeoutMs;
    }

    /** Starts a new session (login, activation). */
    public RefreshToken issue(AppUser user) {
        Instant now = Instant.now();
        return save(user, UUID.randomUUID(), now, now);
    }

    /**
     * Validates the given raw token and, if valid, revokes it and issues its successor in the same
     * session. Reuse of a spent token revokes the whole session.
     */
    // noRollbackFor: the revocations must be committed even though the request fails with 401.
    @Transactional(noRollbackFor = InvalidRefreshTokenException.class)
    public RefreshToken rotate(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new InvalidRefreshTokenException("Refresh token is missing.");
        }
        RefreshToken existing = refreshTokenRepository.findByToken(rawToken)
                .orElseThrow(() -> new InvalidRefreshTokenException("Invalid refresh token."));
        Instant now = Instant.now();

        if (existing.isRevoked()) {
            int revoked = refreshTokenRepository.revokeFamily(existing.family(), now);
            log.warn("Refresh token reuse detected for user [{}]: session {} revoked ({} active token(s))",
                    existing.getUser().getUsername(), existing.family(), revoked);
            throw new InvalidRefreshTokenException("Refresh token has already been used. Please sign in again.");
        }
        if (existing.isExpired()) {
            throw new InvalidRefreshTokenException("Refresh token has expired. Please sign in again.");
        }
        Instant sessionEnd = existing.sessionStart().plusMillis(sessionAbsoluteTimeoutMs);
        if (!now.isBefore(sessionEnd)) {
            refreshTokenRepository.revokeFamily(existing.family(), now);
            throw new InvalidRefreshTokenException("Your session has ended. Please sign in again.");
        }

        existing.setRevokedAt(now);
        refreshTokenRepository.save(existing);
        return save(existing.getUser(), existing.family(), existing.sessionStart(), now);
    }

    /** Ends the session the token belongs to (logout). Unknown or spent tokens are ignored. */
    @Transactional
    public void revokeSession(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return;
        }
        refreshTokenRepository.findByToken(rawToken).ifPresent(token -> {
            int revoked = refreshTokenRepository.revokeFamily(token.family(), Instant.now());
            log.info("User [{}] signed out ({} token(s) revoked)", token.getUser().getUsername(), revoked);
        });
    }

    /** Ends every session of the user (logout everywhere, password reset). */
    @Transactional(propagation = Propagation.REQUIRED)
    public int revokeAll(AppUser user) {
        return refreshTokenRepository.revokeAllForUser(user.getId(), Instant.now());
    }

    private RefreshToken save(AppUser user, UUID family, Instant sessionStartedAt, Instant now) {
        Instant expiresAt = now.plusMillis(refreshTokenExpirationMs);
        Instant sessionEnd = sessionStartedAt.plusMillis(sessionAbsoluteTimeoutMs);
        RefreshToken token = RefreshToken.builder()
                .token(generateSecureToken())
                .user(user)
                .familyId(family)
                .sessionStartedAt(sessionStartedAt)
                .createdAt(now)
                .expiresAt(expiresAt.isBefore(sessionEnd) ? expiresAt : sessionEnd)
                .build();
        return refreshTokenRepository.save(token);
    }

    private String generateSecureToken() {
        byte[] bytes = new byte[48];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
