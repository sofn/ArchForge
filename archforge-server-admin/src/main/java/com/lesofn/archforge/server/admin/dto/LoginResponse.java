package com.lesofn.archforge.server.admin.dto;

import java.util.List;
import org.jspecify.annotations.Nullable;
import lombok.Data;

/**
 * 登录响应DTO - 匹配前端vue-pure-admin期望的格式
 *
 * @author lesofn
 */
@Data
@SuppressWarnings("NullAway.Init")
public class LoginResponse {
    private boolean passwordChangeRequired;
    private boolean totpRequired;
    private @Nullable String challengeId;

    /** 用户头像 */
    private @Nullable String avatar;

    /** 用户名 */
    private @Nullable String username;

    /** 用户昵称 */
    private @Nullable String nickname;

    /** 角色列表 */
    private List<String> roles;

    /** 权限列表 */
    private List<String> permissions;

    /** 访问令牌 */
    private @Nullable String accessToken;

    /** 刷新令牌 */
    private @Nullable String refreshToken;

    /** 过期时间 格式: yyyy/MM/dd HH:mm:ss */
    private @Nullable String expires;
}
