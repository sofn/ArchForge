package com.lesofn.archforge.server.admin.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;
import org.jspecify.annotations.Nullable;

@Data
@SuppressWarnings("NullAway.Init")
public class TotpVerifyRequest {
    @NotBlank
    @Pattern(regexp = "[a-f0-9]{32}")
    private String challengeId;
    @Pattern(regexp = "[0-9]{6}")
    private @Nullable String code;
    @Pattern(regexp = "[A-Za-z0-9_-]{24}")
    private @Nullable String recoveryCode;
}
