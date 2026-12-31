package com.lesofn.archforge.server.admin.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

@Data
@SuppressWarnings("NullAway.Init")
public class TotpConfirmRequest {
    @NotBlank
    @Pattern(regexp = "[a-f0-9]{32}")
    private String enrollmentId;
    @NotBlank
    @Pattern(regexp = "[0-9]{6}")
    private String code;
}
