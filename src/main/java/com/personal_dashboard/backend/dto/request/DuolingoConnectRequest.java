package com.personal_dashboard.backend.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class DuolingoConnectRequest {

    @NotNull
    @Pattern(regexp = "[\\p{L}\\p{N}._-]{1,64}", message = "That doesn’t look like a Duolingo username")
    private String username;
}
