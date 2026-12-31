package com.personal_dashboard.backend.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;

/** Both keys, or neither to use the ones already saved. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class StravaConnectRequest {

    @Pattern(regexp = "\\d{1,12}", message = "The Client ID is a number")
    private String clientId;

    @ToString.Exclude
    @Pattern(regexp = "[0-9a-fA-F]{20,80}", message = "That doesn’t look like a Client Secret")
    private String clientSecret;

    /** Where the app is running, checked against the allowed origins. */
    @NotBlank
    private String origin;

    /** The page to come back to. */
    @NotBlank
    @Pattern(regexp = "/[a-z]+(\\?view=[a-z]+)?", message = "Unknown page")
    private String returnTo;
}
