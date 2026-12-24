package com.shecancode.attendence.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Data
@Schema(description = "Payload to exchange a refresh token for a new access token")
public class RefreshTokenRequest {

    @Schema(description = "Optional: browsers send the refresh token in the HttpOnly cookie instead. "
            + "Only for clients that cannot use cookies.")
    private String refreshToken;
}
