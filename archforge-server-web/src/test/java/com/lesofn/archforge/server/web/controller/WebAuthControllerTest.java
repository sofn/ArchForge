package com.lesofn.archforge.server.web.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.any;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

import com.lesofn.archforge.infrastructure.auth.service.UserSessionRevoker;
import com.lesofn.archforge.infrastructure.annotation.RateLimit;
import com.lesofn.archforge.server.web.service.RegistrationPolicy;
import com.lesofn.archforge.server.web.errors.WebAuthException;
import com.lesofn.archforge.server.web.errors.WebAuthErrorCode;
import static org.mockito.Mockito.doThrow;
import com.lesofn.archforge.server.web.dto.WebSendVerificationCodeRequest;
import com.lesofn.archforge.server.web.dto.WebLoginRequest;
import com.lesofn.archforge.server.web.service.VerificationCodeService;
import com.lesofn.archforge.server.web.service.WebRefreshTokenService;
import com.lesofn.archforge.infrastructure.auth.PasswordLifecyclePolicy;
import com.lesofn.archforge.infrastructure.config.ArchForgeProperties;
import com.lesofn.archforge.user.api.domain.SysUser;
import com.lesofn.archforge.user.api.errors.AdminUserException;
import com.lesofn.archforge.user.api.service.SysUserService;
import org.springframework.security.crypto.password.PasswordEncoder;
import java.lang.reflect.Method;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import java.util.function.Supplier;
import static org.mockito.Mockito.lenient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Login hardening: IP rate limiting wired and no account-state leakage in failure messages. */
@ExtendWith(MockitoExtension.class)
class WebAuthControllerTest {

    private static final String GENERIC_FAILURE = "用户名或密码错误";

    @Mock
    private SysUserService sysUserService;

    @Mock
    private PasswordEncoder passwordEncoderPort;

    @Mock
    private WebRefreshTokenService webRefreshTokenService;

    @Mock
    private VerificationCodeService verificationCodeService;

    @Mock
    private RegistrationPolicy registrationPolicy;

    private WebAuthController controller;

    @BeforeEach
    void setUp() {
        lenient().when(webRefreshTokenService.withUserLock(any(), any())).thenAnswer(invocation -> {
            Supplier<?> action = invocation.getArgument(1);
            return action.get();
        });
        controller = new WebAuthController(sysUserService, passwordEncoderPort, webRefreshTokenService, mock(
                UserSessionRevoker.class), verificationCodeService, registrationPolicy, new PasswordLifecyclePolicy(new ArchForgeProperties()));
    }

    @Test
    void loginIsRateLimitedPerIpLikeAdminSide() throws Exception {
        Method login = WebAuthController.class.getMethod("login", WebLoginRequest.class);
        RateLimit rateLimit = login.getAnnotation(RateLimit.class);
        assertNotNull(rateLimit, "login must be protected by @RateLimit");
        assertEquals(RateLimit.LimitType.IP, rateLimit.limitType());
        assertEquals(60, rateLimit.time());
        assertEquals(5, rateLimit.maxCount());
    }

    @Test
    void disabledAccountDoesNotLeakAccountState() {
        SysUser disabled = new SysUser();
        disabled.setUserId(1L);
        disabled.setUsername("bob");
        disabled.disable();
        when(sysUserService.findByUsername("bob")).thenReturn(Optional.of(disabled));
        when(sysUserService.findById(1L)).thenReturn(Optional.of(disabled));

        AdminUserException ex = assertThrows(
                AdminUserException.class, () -> controller.login(loginRequest("bob", "whatever")));

        assertEquals(GENERIC_FAILURE, ex.getMessage());
    }

    @Test
    void wrongPasswordUsesGenericMessage() {
        SysUser active = new SysUser();
        active.setUserId(1L);
        active.setUsername("bob");
        active.prepareForCreate("encoded");
        when(sysUserService.findByUsername("bob")).thenReturn(Optional.of(active));
        when(sysUserService.findById(1L)).thenReturn(Optional.of(active));
        when(passwordEncoderPort.matches("wrong", "encoded")).thenReturn(false);

        AdminUserException ex = assertThrows(
                AdminUserException.class, () -> controller.login(loginRequest("bob", "wrong")));

        assertEquals(GENERIC_FAILURE, ex.getMessage());
    }

    /** "+" and one-letter local parts are valid e-mail, but not valid usernames — registration answered 500. */
    @Test
    void usernameIsBuiltFromAnyValidEmail() {
        assertEquals("john_test", controller.generateUsername("john+test@example.com"));
        assertEquals("a_", controller.generateUsername("a@example.com"));
        assertEquals("plain.name", controller.generateUsername("plain.name@example.com"));
    }

    /** "Not registered" tells anyone which addresses are customers. Unknown addresses get the same answer, no mail. */
    @Test
    void forgotPasswordDoesNotSayWhetherTheAddressIsRegistered() {
        WebSendVerificationCodeRequest request = new WebSendVerificationCodeRequest("nobody@example.com", "reset_password");

        assertEquals(true, controller.forgotPassword(request));
        assertEquals(true, controller.sendVerificationCode(request));
        verify(verificationCodeService, never()).send(anyString(), any());
    }

    @Test
    void unknownUserUsesGenericMessage() {
        when(sysUserService.findByUsername("ghost")).thenReturn(Optional.empty());
        when(sysUserService.findByEmail("ghost")).thenReturn(Optional.empty());

        AdminUserException ex = assertThrows(
                AdminUserException.class, () -> controller.login(loginRequest("ghost", "x")));

        assertEquals(GENERIC_FAILURE, ex.getMessage());
    }

    private WebLoginRequest loginRequest(String username, String password) {
        WebLoginRequest request = new WebLoginRequest();
        request.setUsername(username);
        request.setPassword(password);
        return request;
    }

    @Test
    void disabledRegistrationCannotSendVerificationMail() {
        doThrow(new WebAuthException(WebAuthErrorCode.REGISTER_DISABLED)).when(registrationPolicy).requireEnabled();
        WebSendVerificationCodeRequest request = new WebSendVerificationCodeRequest("new@example.com", "register");
        assertThrows(WebAuthException.class, () -> controller.sendVerificationCode(request));
        verify(verificationCodeService, never()).send(anyString(), any());
    }

}
