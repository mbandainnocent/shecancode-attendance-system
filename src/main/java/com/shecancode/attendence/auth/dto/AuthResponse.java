package com.shecancode.attendence.auth.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

// username/fullName/role/accountStatus are already embedded in accessToken's claims,
// so the client decodes the JWT instead of reading them off this response.
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuthResponse {
    private String accessToken;
    // Also set as an HttpOnly cookie. Omitted here once app.auth.refresh-token-in-body is false.
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    private String refreshToken;
    private String tokenType;
    // Access token lifetime in seconds, for the client to schedule its own refresh.
    private long expiresIn;
    // The signed-in user's profile (name, role, profile picture...), same shape as GET /api/v1/users/me.
    private com.shecancode.attendence.auth.dto.UserProfileResponse user;
}
