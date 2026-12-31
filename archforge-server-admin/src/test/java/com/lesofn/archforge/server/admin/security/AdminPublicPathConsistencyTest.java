package com.lesofn.archforge.server.admin.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.lesofn.archforge.server.admin.config.AdminSaTokenConfig;
import com.lesofn.archforge.server.admin.controller.auth.LoginController;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * A path on the login-free list with no endpoint behind it is a pre-opened slot: whoever adds an
 * endpoint there later ships it unauthenticated without noticing ({@code /admin/auth/register} was
 * exactly that). Every public {@code /admin/auth/**} path must be a real {@link LoginController} endpoint.
 */
@Tag("contract")
class AdminPublicPathConsistencyTest {

    @Test
    void everyPublicAuthPathIsARealLoginControllerEndpoint() {
        Set<String> real = loginControllerPaths();
        List<String> orphans = new ArrayList<>();
        for (String path : AdminSaTokenConfig.PUBLIC_PATHS) {
            if (path.startsWith("/admin/auth/") && !real.contains(path)) {
                orphans.add(path);
            }
        }

        assertEquals(List.of(), orphans, "login-free paths without a LoginController endpoint; real: " + real);
    }

    @Test
    void registerIsNotPubliclyReserved() {
        assertFalse(AdminSaTokenConfig.PUBLIC_PATHS.contains("/admin/auth/register"));
    }

    @Test
    void sensitiveAuthEndpointsStayBehindLogin() {
        // these resolve the caller from the session or write to Redis — they must never be on the public list
        for (String path : List.of("/admin/auth/logout", "/admin/auth/getLoginUserInfo", "/admin/auth/getRouters",
                "/admin/auth/get-async-routes", "/admin/idempotent/token", "/admin/user/totp", "/admin/user/totp/setup",
                "/admin/user/totp/confirm", "/admin/user/totp/disable", "/admin/user/totp/recovery-codes")) {
            assertFalse(AdminSaTokenConfig.PUBLIC_PATHS.contains(path), path);
        }
    }

    @Test
    void totpVerificationIsAnExactRateLimitedPostOnly() throws NoSuchMethodException {
        Method method = LoginController.class.getDeclaredMethod("verifyTotp",
                com.lesofn.archforge.server.admin.dto.request.TotpVerifyRequest.class);
        RequestMapping mapping = Objects.requireNonNull(AnnotatedElementUtils.findMergedAnnotation(method,
                RequestMapping.class));
        assertEquals(List.of(org.springframework.web.bind.annotation.RequestMethod.POST), List.of(mapping.method()));
        assertEquals(List.of("/totp/verify"), List.of(mapping.path()));
        com.lesofn.archforge.infrastructure.annotation.RateLimit rate = Objects.requireNonNull(
                AnnotatedElementUtils.findMergedAnnotation(method,
                        com.lesofn.archforge.infrastructure.annotation.RateLimit.class));
        assertEquals(com.lesofn.archforge.infrastructure.annotation.RateLimit.LimitType.IP, rate.limitType());
        assertEquals(5, rate.maxCount());
        assertEquals(List.of("/admin/auth/totp/verify"), AdminSaTokenConfig.PUBLIC_PATHS.stream()
                .filter(path -> path.contains("totp")).toList());
    }

    private static Set<String> loginControllerPaths() {
        String base = Objects.requireNonNull(
                AnnotatedElementUtils.findMergedAnnotation(LoginController.class, RequestMapping.class)).path()[0];
        Set<String> paths = new TreeSet<>();
        for (Method method : LoginController.class.getDeclaredMethods()) {
            RequestMapping mapping = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
            if (mapping != null) {
                for (String path : mapping.path()) {
                    paths.add(base + path);
                }
            }
        }
        return paths;
    }
}
