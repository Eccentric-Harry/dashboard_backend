package com.personal_dashboard.backend.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** A phrase of the user's own. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PhraseRequest {

    @NotBlank(message = "Write the Spanish")
    @Size(max = 120, message = "Keep it to one phrase")
    private String es;

    @NotBlank(message = "Write what it means")
    @Size(max = 120, message = "Keep it to one phrase")
    private String en;
}
