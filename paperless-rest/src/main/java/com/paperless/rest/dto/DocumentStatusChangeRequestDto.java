package com.paperless.rest.dto;

import com.paperless.rest.service.model.DocumentStatus;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * DTO for requesting a document status transition.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DocumentStatusChangeRequestDto {

    @NotNull(message = "Target status must not be null")
    private DocumentStatus status;

    @Size(max = 500, message = "Comment must not exceed 500 characters")
    private String comment;

    // SUMMARIZING is only set by the system, a null status is reported by @NotNull
    @JsonIgnore
    @AssertTrue(message = "SUMMARIZING is set by the system only")
    public boolean isStatusAllowedForManualChange() {
        return status != DocumentStatus.SUMMARIZING;
    }
}
