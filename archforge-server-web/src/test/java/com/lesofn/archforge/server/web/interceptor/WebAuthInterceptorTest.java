package com.lesofn.archforge.server.web.interceptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import cn.dev33.satoken.session.SaSession;
import com.lesofn.archforge.infrastructure.auth.LoginContext;
import com.lesofn.archforge.infrastructure.auth.stp.LoginSessionKeys;
import com.lesofn.archforge.infrastructure.auth.stp.StpWebUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.json.JsonMapper;

class WebAuthInterceptorTest {

    private WebAuthInterceptor interceptor;
    private final com.lesofn.archforge.user.api.service.SysUserService users = mock(
            com.lesofn.archforge.user.api.service.SysUserService.class);

    @BeforeEach
    void setUp() {
        interceptor = new WebAuthInterceptor(JsonMapper.builder()
                .build(), users, new com.lesofn.archforge.infrastructure.auth.PasswordLifecyclePolicy(new com.lesofn.archforge.infrastructure.config.ArchForgeProperties()));
        when(users.findById(42L)).thenReturn(java.util.Optional.of(new com.lesofn.archforge.user.api.domain.SysUser()
                .setUserId(42L).setStatus(1).setPasswordChangeRequired(false)));
    }

    @AfterEach
    void tearDown() {
        LoginContext.clearWebUser();
    }

    @Test
    void allowsPublicArticleListAndLogin() throws Exception {
        assertTrue(interceptor.preHandle(
                new MockHttpServletRequest("GET", "/web/articles"),
                new MockHttpServletResponse(),
                new Object()));
        assertTrue(interceptor.preHandle(
                new MockHttpServletRequest("POST", "/web/login"),
                new MockHttpServletResponse(),
                new Object()));
        assertTrue(interceptor.preHandle(
                new MockHttpServletRequest("OPTIONS", "/web/user/profile"),
                new MockHttpServletResponse(),
                new Object()));
    }

    @Test
    void rejectsProtectedPathWhenNotLoggedIn() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        try (MockedStatic<StpWebUtil> mocked = mockStatic(StpWebUtil.class)) {
            mocked.when(StpWebUtil::isLogin).thenReturn(false);

            boolean allowed = interceptor.preHandle(
                    new MockHttpServletRequest("GET", "/web/user/profile"), response, new Object());

            assertFalse(allowed);
            assertEquals(401, response.getStatus());
            assertTrue(response.getContentAsString().contains("未登录或 token 无效"));
        }
    }

    @Test
    void rejectsExpiredOrInvalidLoginState() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        try (MockedStatic<StpWebUtil> mocked = mockStatic(StpWebUtil.class)) {
            mocked.when(StpWebUtil::isLogin).thenReturn(false);

            boolean allowed = interceptor.preHandle(
                    new MockHttpServletRequest("GET", "/web/articles/me"), response, new Object());

            assertFalse(allowed);
            assertEquals(401, response.getStatus());
        }
    }

    @Test
    void populatesWebUserOnPublicFileDownloadWhenLoggedIn() throws Exception {
        SaSession session = mock(SaSession.class);
        when(session.get(LoginSessionKeys.USERNAME)).thenReturn("alice");
        try (MockedStatic<StpWebUtil> mocked = mockStatic(StpWebUtil.class)) {
            mocked.when(StpWebUtil::isLogin).thenReturn(true);
            mocked.when(StpWebUtil::getLoginIdAsLong).thenReturn(42L);
            mocked.when(StpWebUtil::getSession).thenReturn(session);

            boolean allowed = interceptor.preHandle(
                    new MockHttpServletRequest("GET", "/web/file/99"),
                    new MockHttpServletResponse(),
                    new Object());

            assertTrue(allowed);
        }
        // Outside StpWebUtil mock, LoginContext must still hold the populated user until afterCompletion
        assertEquals(42L, LoginContext.getWebUserId());
        assertEquals("alice", LoginContext.getWebUsername());
        interceptor.afterCompletion(new MockHttpServletRequest(), new MockHttpServletResponse(), new Object(), null);
        assertNull(LoginContext.getWebUserId());
    }

    @Test
    void restrictedAuthenticatedSessionCannotUsePublicReadsOrProfileWrites() throws Exception {
        when(users.findById(42L)).thenReturn(java.util.Optional.of(new com.lesofn.archforge.user.api.domain.SysUser()
                .setUserId(42L).setStatus(1).setPasswordChangeRequired(true)));
        SaSession session = mock(SaSession.class);
        try (MockedStatic<StpWebUtil> stp = mockStatic(StpWebUtil.class)) {
            stp.when(StpWebUtil::isLogin).thenReturn(true);
            stp.when(StpWebUtil::getLoginIdAsLong).thenReturn(42L);
            stp.when(StpWebUtil::getSession).thenReturn(session);
            for (String path : java.util.List.of("/web/articles", "/web/categories", "/web/file/99",
                    "/web/articles/me", "/web/user/profile/extra")) {
                assertThrows(com.lesofn.archforge.server.web.errors.WebAuthException.class,
                        () -> interceptor.preHandle(new MockHttpServletRequest("GET", path),
                                new MockHttpServletResponse(), new Object()));
            }
            assertThrows(com.lesofn.archforge.server.web.errors.WebAuthException.class,
                    () -> interceptor.preHandle(new MockHttpServletRequest("PUT", "/web/user/profile"),
                            new MockHttpServletResponse(), new Object()));
            assertTrue(interceptor.preHandle(new MockHttpServletRequest("GET", "/web/user/profile"),
                    new MockHttpServletResponse(), new Object()));
            assertTrue(interceptor.preHandle(new MockHttpServletRequest("POST", "/web/user/change-password"),
                    new MockHttpServletResponse(), new Object()));
            assertTrue(interceptor.preHandle(new MockHttpServletRequest("POST", "/web/logout"),
                    new MockHttpServletResponse(), new Object()));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "restricted", "disabled", "missing"
    })
    void refusedIdentityCannotAuthorizeTheFollowingAnonymousRequestOnTheSameThread(String condition) throws Exception {
        com.lesofn.archforge.user.api.domain.SysUser user = new com.lesofn.archforge.user.api.domain.SysUser()
                .setUserId(42L).setStatus(condition.equals("disabled") ? 0 : 1)
                .setPasswordChangeRequired(condition.equals("restricted"));
        when(users.findById(42L)).thenReturn(condition.equals("missing") ? java.util.Optional.empty()
                : java.util.Optional.of(user));
        try (MockedStatic<StpWebUtil> stp = mockStatic(StpWebUtil.class)) {
            stp.when(StpWebUtil::isLogin).thenReturn(true);
            stp.when(StpWebUtil::getLoginIdAsLong).thenReturn(42L);
            stp.when(StpWebUtil::getSession).thenReturn(mock(SaSession.class));
            assertThrows(com.lesofn.archforge.server.web.errors.WebAuthException.class,
                    () -> interceptor.preHandle(new MockHttpServletRequest("GET", "/web/user/articles"),
                            new MockHttpServletResponse(), new Object()));
            assertFalse(LoginContext.hasWebUserOverride());
            stp.when(StpWebUtil::isLogin).thenReturn(false);
            for (String method : java.util.List.of("GET", "PUT")) {
                MockHttpServletResponse response = new MockHttpServletResponse();
                assertFalse(interceptor.preHandle(new MockHttpServletRequest(method, "/web/user/profile"),
                        response, new Object()));
                assertEquals(401, response.getStatus());
            }
            assertTrue(interceptor.preHandle(new MockHttpServletRequest("GET", "/web/articles"),
                    new MockHttpServletResponse(), new Object()));
            assertNull(LoginContext.getWebUserId());
            assertNull(LoginContext.getWebUsername());
        }
    }
}
