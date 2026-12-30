package com.personal_dashboard.backend.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/** A hello (a conversation started) or a line of evidence. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class YearMomentRequest {

    @NotNull(message = "kind is required")
    @Pattern(regexp = "HELLO|EVIDENCE", message = "kind must be HELLO or EVIDENCE")
    private String kind;

    /** EVIDENCE only; a hello always belongs to "people". */
    private String pillar;

    @NotNull(message = "Date is required")
    private LocalDate date;

    @Size(max = 200, message = "Keep it to 200 characters")
    private String text;

    @Pattern(regexp = "^[a-z0-9-]{1,40}$", message = "Unknown step")
    private String step;

    @Size(max = 40, message = "Name is too long")
    private String person;

    @Min(value = 1, message = "expected must be 1–5")
    @Max(value = 5, message = "expected must be 1–5")
    private Integer expected;

    @Min(value = 1, message = "actual must be 1–5")
    @Max(value = 5, message = "actual must be 1–5")
    private Integer actual;

    @Size(max = 200, message = "Keep the question to 200 characters")
    private String followUp;
}
