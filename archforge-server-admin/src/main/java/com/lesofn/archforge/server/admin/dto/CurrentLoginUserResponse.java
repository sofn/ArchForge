package com.lesofn.archforge.server.admin.dto;

import java.util.Set;
import lombok.Data;

/**
 * 当前登录用户信息 DTO
 *
 * @author sofn
 */
@Data
@SuppressWarnings("NullAway.Init")
public class CurrentLoginUserResponse {
    private boolean passwordChangeRequired;
    /** 当前登录用户信息 */
    private UserResponse userInfo;

    /** 角色列表 */
    private String roleKey;

    /** 权限列表 */
    private Set<String> permissions;
}
