package com.lesofn.archforge.server.admin.service.login;

import com.lesofn.archforge.infrastructure.auth.PasswordLifecyclePolicy;
import com.lesofn.archforge.infrastructure.auth.errors.AdminAuthErrorCode;
import com.lesofn.archforge.infrastructure.auth.errors.AdminAuthException;
import com.lesofn.archforge.infrastructure.auth.stp.StpAdminUtil;
import com.lesofn.archforge.user.api.domain.SysUser;
import com.lesofn.archforge.user.api.service.SysUserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/** Re-reads lifecycle state, so expiry and resets apply to existing access tokens too. */
@Component
@RequiredArgsConstructor
public class PasswordLifecycleGuard implements HandlerInterceptor {
    private static final Set<String> ALLOWED = Set.of("GET /admin/auth/getLoginUserInfo",
            "POST /admin/user/change-password", "POST /admin/auth/logout");
    private final SysUserService users;
    private final PasswordLifecyclePolicy policy;

    public boolean requiresChange(Long userId) {
        SysUser user = users.findById(userId).orElseThrow(() -> new AdminAuthException(AdminAuthErrorCode.TOKEN_INVALID));
        if (!user.canLogin()) {
            throw new AdminAuthException(AdminAuthErrorCode.TOKEN_INVALID);
        }
        return policy.requiresChange(user.isPasswordChangeRequired(), user.getPasswordChangedAt());
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (StpAdminUtil.isLogin() && requiresChange(StpAdminUtil.getLoginIdAsLong()) &&
                !ALLOWED.contains(request.getMethod() + " " + request.getRequestURI())) {
            throw new AdminAuthException(AdminAuthErrorCode.PASSWORD_CHANGE_REQUIRED);
        }
        return true;
    }
}
