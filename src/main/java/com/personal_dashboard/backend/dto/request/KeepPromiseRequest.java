package com.personal_dashboard.backend.dto.request;

import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** The promise was kept today, in full or the small version. A null size takes it back. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class KeepPromiseRequest {

    @Pattern(regexp = "FULL|SMALL", message = "size must be FULL or SMALL")
    private String size;
}
