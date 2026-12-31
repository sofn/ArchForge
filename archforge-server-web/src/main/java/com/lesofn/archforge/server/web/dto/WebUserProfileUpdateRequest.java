package com.lesofn.archforge.server.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** The identity and all permission fields come from the current session, never the request. */
@Data
@SuppressWarnings("NullAway.Init")
public class WebUserProfileUpdateRequest {
    @NotBlank
    @Size(max = 32)
    private String nickname;
    @NotNull
    @Size(max = 512)
    @Pattern(regexp = "^(?:$|/(?!/)[^\\s\\\\]*|https?://[A-Za-z0-9][^\\s\\\\]*)$",
            message = "头像必须是站内路径或 HTTP(S) 地址")
    private String avatar;
}
