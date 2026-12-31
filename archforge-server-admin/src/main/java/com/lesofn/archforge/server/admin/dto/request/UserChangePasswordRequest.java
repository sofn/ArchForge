package com.lesofn.archforge.server.admin.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** Password values use the same RSA-OAEP transport as admin login. */
@Data
@SuppressWarnings("NullAway.Init")
public class UserChangePasswordRequest {
    @NotBlank
    @Size(max = 1024)
    @Schema(description = "RSA-OAEP encrypted current password")
    private String oldPassword;
    @NotBlank
    @Size(max = 1024)
    @Schema(description = "RSA-OAEP encrypted new password; 8-64 characters, upper/lower case and digit")
    private String newPassword;
    @NotBlank
    @Size(max = 1024)
    @Schema(description = "RSA-OAEP encrypted confirmation of the new password")
    private String confirmPassword;
}
