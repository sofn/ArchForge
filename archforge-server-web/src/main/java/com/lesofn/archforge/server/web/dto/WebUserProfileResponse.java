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
public class WebUserProfileResponse {
    private boolean passwordChangeRequired;

    private Long userId;
    private String username;
    private String nickname;
    private String avatar;
}
