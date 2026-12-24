package com.shecancode.attendence.auth.security;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * The refresh token travels in an HttpOnly cookie, out of reach of page JavaScript:
 * HttpOnly, Secure, SameSite (Strict by default) and scoped to {@code /api/v1/auth}, so the
 * browser only sends it to refresh and logout. The frontend calls those endpoints with
 * credentials included ({@code fetch(..., {credentials: 'include'})}).
 * <p>
 * {@code app.auth.refresh-cookie.*} configures it; {@code app.auth.refresh-token-in-body}
 * (default true, for the transition) also returns the token in JSON. Set it to false once the
 * frontend relies on the cookie.
 */
@Component
public class RefreshTokenCookies {

    private final String name;
    private final String path;
    private final String sameSite;
    private final boolean secure;
    private final String domain;
    private final boolean tokenInBody;
    private final Duration maxAge;

    public RefreshTokenCookies(
            @Value("${app.auth.refresh-cookie.name:scc_refresh}") String name,
            @Value("${app.auth.refresh-cookie.path:/api/v1/auth}") String path,
            @Value("${app.auth.refresh-cookie.same-site:Strict}") String sameSite,
            @Value("${app.auth.refresh-cookie.secure:true}") boolean secure,
            @Value("${app.auth.refresh-cookie.domain:}") String domain,
            @Value("${app.auth.refresh-token-in-body:true}") boolean tokenInBody,
            @Value("${app.jwt.session-absolute-timeout-ms:604800000}") long sessionAbsoluteTimeoutMs) {
        this.name = name;
        this.path = path;
        this.sameSite = sameSite;
        this.secure = secure;
        this.domain = domain == null || domain.isBlank() ? null : domain.trim();
        this.tokenInBody = tokenInBody;
        this.maxAge = Duration.ofMillis(sessionAbsoluteTimeoutMs);
    }

    /** Set-Cookie header value carrying the token. */
    public String create(String refreshToken) {
        return base(refreshToken).maxAge(maxAge).build().toString();
    }

    /** Set-Cookie header value that deletes the cookie. */
    public String clear() {
        return base("").maxAge(Duration.ZERO).build().toString();
    }

    public String headerName() {
        return HttpHeaders.SET_COOKIE;
    }

    /** The token from the request's cookie, or null. */
    public String read(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (name.equals(cookie.getName()) && cookie.getValue() != null && !cookie.getValue().isBlank()) {
                return cookie.getValue();
            }
        }
        return null;
    }

    public boolean tokenInBody() {
        return tokenInBody;
    }

    private ResponseCookie.ResponseCookieBuilder base(String value) {
        ResponseCookie.ResponseCookieBuilder builder = ResponseCookie.from(name, value)
                .httpOnly(true)
                .secure(secure)
                .sameSite(sameSite)
                .path(path);
        if (domain != null) {
            builder.domain(domain);
        }
        return builder;
    }
}
