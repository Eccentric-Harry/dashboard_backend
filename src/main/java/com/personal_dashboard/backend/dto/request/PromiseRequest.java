package com.personal_dashboard.backend.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/** This week's if-then plan. Saving again changes it; days already kept stay kept. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PromiseRequest {

    @NotBlank(message = "focus is required")
    private String focus;

    @NotBlank(message = "Say when you'll do it")
    @Size(max = 80, message = "Keep the moment to 80 characters")
    private String cue;

    @NotBlank(message = "Say what you'll do")
    @Size(max = 100, message = "Keep it to 100 characters")
    private String action;

    @NotBlank(message = "Add a version for a hard day")
    @Size(max = 100, message = "Keep it to 100 characters")
    private String small;

    @NotEmpty(message = "Pick at least one day")
    @Size(max = 7, message = "A week has seven days")
    private List<@NotNull @Min(value = 1, message = "Days run 1–7") @Max(value = 7, message = "Days run 1–7") Integer> days;

    @Pattern(regexp = "^$|([01]\\d|2[0-3]):[0-5]\\d", message = "Reminder time must be HH:mm")
    private String remindAt;
}
