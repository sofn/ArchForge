package com.lesofn.archforge.server.admin.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
@SuppressWarnings("NullAway.Init")
public class TotpSetupRequest {
    @NotBlank
    @Size(max = 4096)
    private String password;
}
