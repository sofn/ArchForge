package com.lesofn.archforge.infrastructure.auth;

import cn.dev33.satoken.exception.SaTokenContextException;
import com.lesofn.archforge.infrastructure.auth.errors.AdminAuthErrorCode;
import org.jspecify.annotations.Nullable;
import com.lesofn.archforge.infrastructure.auth.errors.AdminAuthException;
import com.lesofn.archforge.common.auth.RoleInfo;
import com.lesofn.archforge.common.auth.SystemLoginUser;
import com.lesofn.archforge.infrastructure.auth.stp.LoginSessionKeys;
import com.lesofn.archforge.infrastructure.auth.stp.StpAdminUtil;
import com.lesofn.archforge.infrastructure.auth.stp.StpWebUtil;
import java.util.Optional;

public final class LoginContext {

    private static final ThreadLocal<Long> OVERRIDE_WEB_USER_ID = new ThreadLocal<>();
    private static final ThreadLocal<String> OVERRIDE_WEB_USERNAME = new ThreadLocal<>();

    private LoginContext() {
    }

    public static SystemLoginUser getAdminUser() {
        return findAdminUser().orElseThrow(() -> new AdminAuthException(AdminAuthErrorCode.USER_FAIL_TO_GET_USER_INFO));
    }

    public static Optional<SystemLoginUser> findAdminUser() {
        try {
            if (!StpAdminUtil.isLogin()) {
                return Optional.empty();
            }
        } catch (SaTokenContextException e) {
            // sa-token context is bound by its own filter; callers earlier in the chain
            // (e.g. request-log enricher) must degrade to "no admin user" instead of 500.
            return Optional.empty();
        }
        Object value = StpAdminUtil.getSession().get(LoginSessionKeys.LOGIN_USER);
        if (value instanceof SystemLoginUser loginUser) {
            return Optional.ofNullable(restoreAuthorities(loginUser));
        }
        return Optional.empty();
    }

    public static Long getAdminUserId() {
        try {
            return getAdminUser().getUserId();
        } catch (AdminAuthException e) {
            throw new AdminAuthException(AdminAuthErrorCode.USER_FAIL_TO_GET_USER_ID);
        }
    }

    public static boolean isAdmin() { return findAdminUser().map(SystemLoginUser::isAdmin).orElse(false); }

    public static void setWebUser(Long userId, @Nullable String username) {
        OVERRIDE_WEB_USER_ID.set(userId);
        OVERRIDE_WEB_USERNAME.set(username);
    }

    public static void clearWebUser() {
        OVERRIDE_WEB_USER_ID.remove();
        OVERRIDE_WEB_USERNAME.remove();
    }

    public static boolean hasWebUserOverride() {
        return OVERRIDE_WEB_USER_ID.get() != null;
    }

    public static @Nullable Long getWebUserId() {
        Long override = OVERRIDE_WEB_USER_ID.get();
        if (override != null) {
            return override;
        }
        try {
            return StpWebUtil.isLogin() ? StpWebUtil.getLoginIdAsLong() : null;
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    public static @Nullable String getWebUsername() {
        String override = OVERRIDE_WEB_USERNAME.get();
        if (override != null) {
            return override;
        }
        try {
            if (!StpWebUtil.isLogin()) {
                return null;
            }
            Object username = StpWebUtil.getSession().get(LoginSessionKeys.USERNAME);
            return username instanceof String value ? value : null;
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    public static @Nullable SystemLoginUser restoreAuthorities(@Nullable SystemLoginUser loginUser) {
        if (loginUser == null) {
            return null;
        }
        if (loginUser.isAdmin()) {
            grantIfAbsent(loginUser, "ROLE_ADMIN");
        }
        grantIfAbsent(loginUser, "ROLE_USER");
        RoleInfo roleInfo = loginUser.getRoleInfo();
        if (roleInfo != null && roleInfo.getMenuPermissions() != null) {
            for (String permission : roleInfo.getMenuPermissions()) {
                if (permission != null && !permission.isBlank()) {
                    grantIfAbsent(loginUser, permission);
                }
            }
        }
        return loginUser;
    }

    private static void grantIfAbsent(SystemLoginUser loginUser, String authority) {
        loginUser.grantAppPermission(authority);
    }
}
