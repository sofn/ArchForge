package com.lesofn.archforge.server.web.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@SuppressWarnings("NullAway.Init")
public class WebLoginResponse {
    private boolean passwordChangeRequired;

    private Long userId;
    private String username;
    private String nickname;
    private String avatar;
    private String accessToken;
    private String tokenName;
    private String refreshToken;
    private String expires;
}
