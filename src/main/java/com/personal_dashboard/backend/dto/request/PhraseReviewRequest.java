package com.personal_dashboard.backend.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** How saying a phrase out loud went. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PhraseReviewRequest {

    @NotNull(message = "result is required")
    @Pattern(regexp = "GOT|NEARLY|AGAIN", message = "result must be GOT, NEARLY or AGAIN")
    private String result;
}
