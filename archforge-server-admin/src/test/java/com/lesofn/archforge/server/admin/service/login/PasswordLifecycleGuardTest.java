package com.lesofn.archforge.server.admin.service.login;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import com.lesofn.archforge.infrastructure.auth.PasswordLifecyclePolicy;
import com.lesofn.archforge.infrastructure.auth.errors.AdminAuthErrorCode;
import com.lesofn.archforge.infrastructure.auth.errors.AdminAuthException;
import com.lesofn.archforge.infrastructure.auth.stp.StpAdminUtil;
import com.lesofn.archforge.infrastructure.config.ArchForgeProperties;
import com.lesofn.archforge.user.api.domain.SysUser;
import com.lesofn.archforge.user.api.service.SysUserService;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

@Tag("P0")
class PasswordLifecycleGuardTest {
    @Test
    void restrictedSessionHasOnlyExactIdentityPasswordAndLogoutExceptions() {
        SysUserService users = mock(SysUserService.class);
        SysUser user = new SysUser().setUserId(7L).setStatus(1);
        when(users.findById(7L)).thenReturn(Optional.of(user));
        PasswordLifecycleGuard guard = new PasswordLifecycleGuard(users, new PasswordLifecyclePolicy(new ArchForgeProperties()));
        try (MockedStatic<StpAdminUtil> stp = mockStatic(StpAdminUtil.class)) {
            stp.when(StpAdminUtil::isLogin).thenReturn(true);
            stp.when(StpAdminUtil::getLoginIdAsLong).thenReturn(7L);
            for (String allowed : List.of("GET /admin/auth/getLoginUserInfo", "POST /admin/user/change-password",
                    "POST /admin/auth/logout")) {
                String[] parts = allowed.split(" ", 2);
                assertTrue(guard.preHandle(new MockHttpServletRequest(parts[0], parts[1]),
                        new MockHttpServletResponse(), new Object()));
            }
            for (String denied : List.of("GET /admin/auth/getRouters", "GET /admin/auth/get-async-routes",
                    "GET /admin/user", "POST /admin/auth/getLoginUserInfo", "GET /admin/user/change-password",
                    "GET /admin/auth/getLoginUserInfo/extra", "GET /admin/auth/getConfig")) {
                String[] parts = denied.split(" ", 2);
                AdminAuthException error = assertThrows(AdminAuthException.class,
                        () -> guard.preHandle(new MockHttpServletRequest(parts[0], parts[1]),
                                new MockHttpServletResponse(), new Object()));
                assertEquals(AdminAuthErrorCode.PASSWORD_CHANGE_REQUIRED.getCode(), error.getErrorInfo().getCode());
            }
            user.setPasswordChangeRequired(false);
            assertTrue(guard.preHandle(new MockHttpServletRequest("GET", "/admin/user"),
                    new MockHttpServletResponse(), new Object()));
        }
    }
}
