package com.lesofn.archforge.server.web.interceptor;

import com.lesofn.archforge.infrastructure.auth.stp.LoginSessionKeys;
import org.jspecify.annotations.Nullable;
import com.lesofn.archforge.infrastructure.auth.stp.StpWebUtil;
import com.lesofn.archforge.infrastructure.auth.LoginContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
public class WebAuthInterceptor implements HandlerInterceptor {

    private final ObjectMapper objectMapper;
    private final com.lesofn.archforge.user.api.service.SysUserService users;
    private final com.lesofn.archforge.infrastructure.auth.PasswordLifecyclePolicy passwordLifecyclePolicy;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        boolean authorized = false;
        try {
            authorized = authorize(request, response);
            return authorized;
        } finally {
            // Spring does not call afterCompletion when this interceptor refuses or throws from preHandle.
            if (!authorized) {
                LoginContext.clearWebUser();
            }
        }
    }

    private boolean authorize(HttpServletRequest request, HttpServletResponse response) throws Exception {
        if (LoginContext.hasWebUserOverride()) {
            enforceLifecycle(request);
            return true;
        }
        if (isPublicRequest(request)) {
            tryPopulateWebUser();
            enforceLifecycle(request);
            return true;
        }
        if (!StpWebUtil.isLogin()) {
            writeUnauthorized(request, response);
            return false;
        }
        populateWebUser();
        enforceLifecycle(request);
        return true;
    }

    private void enforceLifecycle(HttpServletRequest request) {
        Long userId = LoginContext.getWebUserId();
        if (userId == null || "OPTIONS".equals(request.getMethod())) {
            return;
        }
        com.lesofn.archforge.user.api.domain.SysUser user = users.findById(userId)
                .orElseThrow(() -> new com.lesofn.archforge.server.web.errors.WebAuthException("登录状态失效"));
        if (!user.canLogin()) {
            throw new com.lesofn.archforge.server.web.errors.WebAuthException("登录状态失效");
        }
        boolean necessary = ("GET".equals(request.getMethod()) && "/web/user/profile".equals(request.getRequestURI())) ||
                ("POST".equals(request.getMethod()) && java.util.Set.of("/web/user/change-password", "/web/logout")
                        .contains(request.getRequestURI()));
        if (!necessary && passwordLifecyclePolicy.requiresChange(user.isPasswordChangeRequired(),
                user.getPasswordChangedAt())) {
            throw new com.lesofn.archforge.server.web.errors.WebAuthException(com.lesofn.archforge.server.web.errors.WebAuthErrorCode.PASSWORD_CHANGE_REQUIRED);
        }
    }

    private void tryPopulateWebUser() {
        try {
            if (StpWebUtil.isLogin()) {
                populateWebUser();
            }
        } catch (RuntimeException ignored) {
            // Public requests proceed anonymously when no sa-token context or valid session is present.
        }
    }

    private void populateWebUser() {
        Long userId = StpWebUtil.getLoginIdAsLong();
        Object username = StpWebUtil.getSession().get(LoginSessionKeys.USERNAME);
        LoginContext.setWebUser(userId, username instanceof String value ? value : null);
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler,
            @Nullable Exception ex)
            throws Exception {
        LoginContext.clearWebUser();
    }

    private boolean isPublicRequest(HttpServletRequest request) {
        String method = request.getMethod();
        String uri = request.getRequestURI();
        if ("OPTIONS".equalsIgnoreCase(method)) {
            return true;
        }
        if ("GET".equalsIgnoreCase(method) && uri.equals("/web/categories")) {
            return true;
        }
        if ("GET".equalsIgnoreCase(method) && isPublicArticlePath(uri)) {
            return true;
        }
        if ("GET".equalsIgnoreCase(method) && uri.startsWith("/web/file/")) {
            return true;
        }
        return "POST".equalsIgnoreCase(method) && java.util.Set.of("/web/login", "/web/refresh-token",
                "/web/verification-code/send", "/web/register", "/web/forgot-password", "/web/reset-password")
                .contains(uri);
    }

    private boolean isPublicArticlePath(String uri) {
        if (uri.equals("/web/articles")) {
            return true;
        }
        if (!uri.startsWith("/web/articles/")) {
            return false;
        }
        return !uri.equals("/web/articles/me") && !uri.startsWith("/web/articles/me/");
    }

    private void writeUnauthorized(HttpServletRequest request, HttpServletResponse response) throws Exception {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        objectMapper.writeValue(
                response.getWriter(),
                Map.of(
                        "type", "about:blank",
                        "title", "Unauthorized",
                        "status", 401,
                        "detail", "未登录或 token 无效",
                        "instance", request.getRequestURI(),
                        "code", 401));
    }
}
