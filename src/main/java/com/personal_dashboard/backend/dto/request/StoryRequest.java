package com.personal_dashboard.backend.dto.request;

import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** One answer to a question people always ask; empty clears it. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StoryRequest {

    @Size(max = 500, message = "Keep it short enough to say in one breath or two (500 characters)")
    private String text;
}
