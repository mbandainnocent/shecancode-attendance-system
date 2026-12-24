package com.shecancode.attendence.auth.service;

import com.shecancode.attendence.auth.model.ActivationToken;
import com.shecancode.attendence.auth.model.AppUser;
import com.shecancode.attendence.auth.model.TokenPurpose;
import com.shecancode.attendence.auth.repository.ActivationTokenRepository;
import com.shecancode.attendence.auth.repository.UserRepository;
import com.shecancode.attendence.auth.util.EmailUtils;
import com.shecancode.attendence.registration.Exception.ActivationTokenException;
import com.shecancode.attendence.registration.Exception.EmailDeliveryException;
import com.shecancode.attendence.registration.Exception.FieldValidationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;

/**
 * Forgotten passwords. A reset link carries a one-time token that is:
 * <ul>
 *   <li>bound to its purpose: a PASSWORD_RESET token cannot activate an account and an
 *       activation token cannot reset a password;</li>
 *   <li>short-lived ({@code app.auth.password-reset-expiry-minutes}, default 60) and single use;
 *       asking again invalidates the previous link;</li>
 *   <li>256 random bits, so it cannot be guessed.</li>
 * </ul>
 * Asking for a link never reveals whether an account exists. Resetting the password signs the
 * user out everywhere (all refresh tokens revoked).
 */
@Slf4j
@Service
public class PasswordResetService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final ActivationTokenRepository tokenRepository;
    private final EmailService emailService;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenService refreshTokenService;
    private final String frontendUrl;
    private final long expiryMinutes;
    private final long cooldownSeconds;

    public PasswordResetService(UserRepository userRepository,
                                ActivationTokenRepository tokenRepository,
                                EmailService emailService,
                                PasswordEncoder passwordEncoder,
                                RefreshTokenService refreshTokenService,
                                @Value("${app.frontend-url}") String frontendUrl,
                                @Value("${app.auth.password-reset-expiry-minutes:60}") long expiryMinutes,
                                @Value("${app.activation.resend-cooldown-seconds:60}") long cooldownSeconds) {
        this.userRepository = userRepository;
        this.tokenRepository = tokenRepository;
        this.emailService = emailService;
        this.passwordEncoder = passwordEncoder;
        this.refreshTokenService = refreshTokenService;
        this.frontendUrl = frontendUrl;
        this.expiryMinutes = expiryMinutes;
        this.cooldownSeconds = cooldownSeconds;
    }

    /**
     * Emails a reset link when an active account has this email. Does nothing otherwise, and also
     * nothing when a link was sent less than the cooldown ago, so the caller always answers the same.
     */
    @Transactional
    public void requestReset(String rawEmail) {
        String email = EmailUtils.normalize(rawEmail);
        AppUser user = userRepository.findByUsername(email).orElse(null);
        if (user == null || !user.isEnabled()) {
            // Not activated yet: the invitation (resend-activation) is the way in, not a reset.
            log.info("Password reset requested for an unknown or inactive account");
            return;
        }
        Instant now = Instant.now();
        boolean recentlySent = tokenRepository.findByUserAndUsedAtIsNull(user).stream()
                .filter(t -> t.effectivePurpose() == TokenPurpose.PASSWORD_RESET)
                .anyMatch(t -> ChronoUnit.SECONDS.between(t.getCreatedAt(), now) < cooldownSeconds);
        if (recentlySent) {
            log.info("Password reset for [{}] skipped: a link was sent less than {}s ago", email, cooldownSeconds);
            return;
        }
        invalidateResetTokens(user, now);
        ActivationToken token = tokenRepository.save(ActivationToken.builder()
                .token(generateSecureToken())
                .user(user)
                .purpose(TokenPurpose.PASSWORD_RESET)
                .createdAt(now)
                .expiresAt(now.plus(expiryMinutes, ChronoUnit.MINUTES))
                .build());
        try {
            emailService.sendPasswordReset(email, user.getFullName(), buildResetUrl(token.getToken()), token.getExpiresAt());
            log.info("Password reset link sent to [{}]", email);
        } catch (EmailDeliveryException e) {
            // Answer like any other request (no account enumeration); the user can ask again.
            log.error("Password reset email to [{}] could not be sent", email, e);
        }
    }

    /** Sets the new password, spends the token and signs the user out of every session. */
    @Transactional
    public void resetPassword(String rawToken, String password, String confirmPassword) {
        if (!password.equals(confirmPassword)) {
            throw new FieldValidationException("confirmPassword", "Password and confirmation do not match.");
        }
        ActivationToken token = tokenRepository.findByToken(rawToken)
                .filter(t -> t.effectivePurpose() == TokenPurpose.PASSWORD_RESET)
                .orElseThrow(() -> new ActivationTokenException("This reset link is invalid. Please request a new one."));
        if (token.isUsed()) {
            throw new ActivationTokenException("This reset link has already been used. Please request a new one.");
        }
        if (token.isExpired()) {
            throw new ActivationTokenException("This reset link has expired. Please request a new one.");
        }
        AppUser user = token.getUser();
        if (!user.isEnabled()) {
            throw new ActivationTokenException("This account is not active.");
        }
        Instant now = Instant.now();
        user.setPassword(passwordEncoder.encode(password));
        userRepository.save(user);
        token.setUsedAt(now);
        invalidateResetTokens(user, now);
        int revoked = refreshTokenService.revokeAll(user);
        log.info("Password reset for [{}]; {} session token(s) revoked", user.getUsername(), revoked);
    }

    private void invalidateResetTokens(AppUser user, Instant when) {
        var outstanding = tokenRepository.findByUserAndUsedAtIsNull(user).stream()
                .filter(t -> t.effectivePurpose() == TokenPurpose.PASSWORD_RESET)
                .toList();
        outstanding.forEach(t -> t.setUsedAt(when));
        tokenRepository.saveAll(outstanding);
    }

    private String buildResetUrl(String token) {
        String base = frontendUrl.endsWith("/") ? frontendUrl.substring(0, frontendUrl.length() - 1) : frontendUrl;
        return base + "/reset-password?token=" + token;
    }

    private static String generateSecureToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
