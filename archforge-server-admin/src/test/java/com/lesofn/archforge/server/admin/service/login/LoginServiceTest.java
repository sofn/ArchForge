package com.lesofn.archforge.server.admin.service.login;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.code.kaptcha.Producer;
import com.lesofn.archforge.common.encrypt.RsaEncrypter;
import com.lesofn.archforge.infrastructure.auth.errors.AdminAuthErrorCode;
import com.lesofn.archforge.infrastructure.auth.errors.AdminAuthException;
import com.lesofn.archforge.user.api.errors.AdminUserErrorCode;
import com.lesofn.archforge.user.api.errors.AdminUserException;
import com.lesofn.archforge.infrastructure.auth.service.LoginAttemptService;
import com.lesofn.archforge.common.auth.SystemLoginUser;
import com.lesofn.archforge.infrastructure.config.ArchForgeProperties;
import com.lesofn.archforge.infrastructure.config.CaptchaType;
import com.lesofn.archforge.common.dictionary.EnumDictionaryRegistry;
import com.lesofn.archforge.common.auth.RoleInfo;
import com.lesofn.archforge.server.admin.dto.CaptchaResponse;
import com.lesofn.archforge.server.admin.dto.LoginConfigResponse;
import com.lesofn.archforge.server.admin.dto.LoginRequest;
import com.lesofn.archforge.server.admin.service.cache.RedisCacheService;
import com.lesofn.archforge.server.admin.service.cache.RedisCacheTemplate;
import com.lesofn.archforge.user.api.domain.SysLoginLog;
import com.lesofn.archforge.user.api.service.SysLoginLogService;
import java.awt.image.BufferedImage;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class LoginServiceTest {

    @Mock
    private AdminLoginUserFactory adminLoginUserFactory;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private TokenService tokenService;

    @Mock
    private com.lesofn.archforge.server.admin.service.user.TotpService totpService;

    @Mock
    private RedisCacheService redisCacheService;

    @Mock
    private LoginAttemptService loginAttemptService;

    @Mock
    private SysLoginLogService loginLogService;

    @Spy
    private ArchForgeProperties appForgeConfig = new ArchForgeProperties();

    @Mock
    private Environment environment;

    @Mock
    private EnumDictionaryRegistry enumDictionaryRegistry;

    @Mock(name = "captchaProducer")
    private Producer captchaProducer;

    @Mock(name = "captchaProducerMath")
    private Producer captchaProducerMath;

    @Mock
    private RedisCacheTemplate<String> captchaCache;

    @InjectMocks
    private LoginService loginService;

    @BeforeEach
    void setUp() {
        when(tokenService.withUserLock(any(), any())).thenAnswer(invocation -> {
            Supplier<?> action = invocation.getArgument(1);
            return action.get();
        });
        ReflectionTestUtils.setField(loginService, "captchaProducer", captchaProducer);
        ReflectionTestUtils.setField(loginService, "captchaProducerMath", captchaProducerMath);
        when(environment.matchesProfiles("prod")).thenReturn(false);
        when(enumDictionaryRegistry.asDictionaryDataMap()).thenReturn(Map.of());
        when(loginLogService.create(any(SysLoginLog.class))).thenReturn(new SysLoginLog());
    }

    @Test
    void login_CaptchaDisabled_Success() {
        appForgeConfig.getCaptcha().setEnabled(false);

        LoginRequest command = new LoginRequest();
        command.setUsername("admin");
        command.setPassword("plain");

        SystemLoginUser loginUser = new SystemLoginUser(1L, false, "admin", "encoded", RoleInfo.EMPTY_ROLE, 1L);
        when(adminLoginUserFactory.load("admin")).thenReturn(loginUser);
        when(passwordEncoder.matches("plain", "encoded")).thenReturn(true);
        when(tokenService.createTokenAndPutUserInCache(loginUser)).thenReturn("token");
        when(tokenService.createRefreshToken(loginUser)).thenReturn("refresh");

        LoginService.LoginResult result = loginService.login(command);

        assertEquals("token", result.getToken());
        assertEquals(loginUser, result.getLoginUser());
        verify(loginAttemptService).clearAttempts("admin");
        verify(loginLogService).create(any(SysLoginLog.class));
    }

    @Test
    void passwordAuthenticationReturnsChallengeWithoutIssuingAnyToken() {
        appForgeConfig.getCaptcha().setEnabled(false);
        LoginRequest command = new LoginRequest();
        command.setUsername("admin");
        command.setPassword("plain");
        SystemLoginUser user = new SystemLoginUser(1L, false, "admin", "encoded", RoleInfo.EMPTY_ROLE, 1L);
        when(adminLoginUserFactory.load("admin")).thenReturn(user);
        when(passwordEncoder.matches("plain", "encoded")).thenReturn(true);
        when(totpService.requiresChallenge(1L)).thenReturn(true);
        when(totpService.createChallenge(1L)).thenReturn("challenge");
        LoginService.LoginResult result = loginService.login(command);
        assertEquals("challenge", result.getChallengeId());
        assertNull(result.getToken());
        assertNull(result.getRefreshToken());
        verify(loginAttemptService, org.mockito.Mockito.never()).clearAttempts(any());
        verify(tokenService, org.mockito.Mockito.never()).createTokenAndPutUserInCache(any());
        verify(tokenService, org.mockito.Mockito.never()).createRefreshToken(any());
    }

    @Test
    void login_BadCredentials_ThrowsAndRecordsFailure() {
        appForgeConfig.getCaptcha().setEnabled(false);

        LoginRequest command = new LoginRequest();
        command.setUsername("admin");
        command.setPassword("plain");

        SystemLoginUser loginUser = new SystemLoginUser(1L, false, "admin", "encoded", RoleInfo.EMPTY_ROLE, 1L);
        when(adminLoginUserFactory.load("admin")).thenReturn(loginUser);
        when(passwordEncoder.matches("plain", "encoded")).thenReturn(false);

        AdminAuthException exception = assertThrows(AdminAuthException.class, () -> loginService.login(command));
        assertEquals(
                AdminAuthErrorCode.USERNAME_PASSWORD_ERROR.getCode(),
                exception.getErrorInfo().getCode());
        verify(loginAttemptService).recordFailure("admin");
    }

    /** An unknown (or disabled, or role-less) account must not be told apart from a wrong password. */
    @Test
    void login_UnknownAccount_AnswersLikeAWrongPassword() {
        appForgeConfig.getCaptcha().setEnabled(false);

        LoginRequest command = new LoginRequest();
        command.setUsername("ghost");
        command.setPassword("plain");
        when(adminLoginUserFactory.load("ghost"))
                .thenThrow(new AdminUserException(AdminUserErrorCode.USER_NON_EXIST, "ghost"));

        AdminAuthException exception = assertThrows(AdminAuthException.class, () -> loginService.login(command));
        assertEquals(
                AdminAuthErrorCode.USERNAME_PASSWORD_ERROR.getCode(),
                exception.getErrorInfo().getCode());
        verify(loginAttemptService).recordFailure("ghost");
    }

    @Test
    void login_CaptchaWrong_ThrowsCaptchaError() {
        appForgeConfig.getCaptcha().setEnabled(true);

        LoginRequest command = new LoginRequest();
        command.setUsername("admin");
        command.setPassword("plain");
        command.setCaptchaCodeKey("uuid");
        command.setCaptchaCode("wrong");

        when(redisCacheService.getCaptchaCache()).thenReturn(captchaCache);
        when(captchaCache.get("uuid")).thenReturn("correct");

        AdminAuthException exception = assertThrows(AdminAuthException.class, () -> loginService.login(command));
        assertEquals(
                AdminAuthErrorCode.CAPTCHA_ERROR.getCode(), exception.getErrorInfo().getCode());
        verify(captchaCache).delete("uuid");
    }

    @Test
    void login_CaptchaMissing_ThrowsCaptchaRequired() {
        appForgeConfig.getCaptcha().setEnabled(true);

        LoginRequest command = new LoginRequest();
        command.setUsername("admin");
        command.setPassword("plain");
        command.setCaptchaCodeKey("uuid");

        AdminAuthException exception = assertThrows(AdminAuthException.class, () -> loginService.login(command));
        assertEquals(
                AdminAuthErrorCode.CAPTCHA_REQUIRED.getCode(),
                exception.getErrorInfo().getCode());
    }

    @Test
    void login_CaptchaExpired_ThrowsCaptchaExpired() {
        appForgeConfig.getCaptcha().setEnabled(true);

        LoginRequest command = new LoginRequest();
        command.setUsername("admin");
        command.setPassword("plain");
        command.setCaptchaCodeKey("uuid");
        command.setCaptchaCode("code");

        when(redisCacheService.getCaptchaCache()).thenReturn(captchaCache);
        when(captchaCache.get("uuid")).thenReturn(null);

        AdminAuthException exception = assertThrows(AdminAuthException.class, () -> loginService.login(command));
        assertEquals(
                AdminAuthErrorCode.CAPTCHA_EXPIRED.getCode(),
                exception.getErrorInfo().getCode());
    }

    @Test
    void generateCaptchaImg_Disabled_ReturnsEmptyDto() {
        appForgeConfig.getCaptcha().setEnabled(false);

        CaptchaResponse captcha = loginService.generateCaptchaImg();

        assertFalse(captcha.getIsCaptchaOn());
        assertTrue(captcha.getCaptchaCodeKey().isEmpty());
        assertTrue(captcha.getCaptchaCodeImg().isEmpty());
    }

    @Test
    void generateCaptchaImg_MathType_Success() {
        appForgeConfig.getCaptcha().setEnabled(true);
        appForgeConfig.setCaptchaType(CaptchaType.MATH);

        when(captchaProducerMath.createText()).thenReturn("1+1@2");
        when(captchaProducerMath.createImage("1+1"))
                .thenReturn(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB));
        when(redisCacheService.getCaptchaCache()).thenReturn(captchaCache);

        CaptchaResponse captcha = loginService.generateCaptchaImg();

        assertTrue(captcha.getIsCaptchaOn());
        assertNotNull(captcha.getCaptchaCodeKey());
        assertNotNull(captcha.getCaptchaCodeImg());
        verify(captchaCache).set(eq(captcha.getCaptchaCodeKey()), eq("2"));
    }

    @Test
    void generateCaptchaImg_CharType_Success() {
        appForgeConfig.getCaptcha().setEnabled(true);
        appForgeConfig.setCaptchaType(CaptchaType.CHAR);

        when(captchaProducer.createText()).thenReturn("abcd");
        when(captchaProducer.createImage("abcd"))
                .thenReturn(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB));
        when(redisCacheService.getCaptchaCache()).thenReturn(captchaCache);

        CaptchaResponse captcha = loginService.generateCaptchaImg();

        assertTrue(captcha.getIsCaptchaOn());
        assertNotNull(captcha.getCaptchaCodeKey());
        assertNotNull(captcha.getCaptchaCodeImg());
        verify(captchaCache).set(eq(captcha.getCaptchaCodeKey()), eq("abcd"));
    }

    @Test
    void getConfig_ReturnsCaptchaStatusAndDictionary() {
        appForgeConfig.getCaptcha().setEnabled(true);

        LoginConfigResponse config = loginService.getConfig();

        assertTrue(config.getIsCaptchaOn());
        assertNotNull(config.getDictionary());
    }

    @Test
    void getConfig_ReportsTheDeployedDesignerSwitch() {
        when(environment.getProperty("arch-forge.designer.enabled", Boolean.class, false)).thenReturn(false, true);
        assertFalse(loginService.getConfig().isDesignerEnabled());
        assertTrue(loginService.getConfig().isDesignerEnabled());
    }

    @Test
    void decryptPassword_NonProdInvalidInput_FallsBackToPlain() {
        appForgeConfig.setRsaPrivateKey(null);

        String result = loginService.decryptPassword("plainPassword");

        assertEquals("plainPassword", result);
    }

    @Test
    void decryptPassword_Success() throws Exception {
        Map<String, String> keys = RsaEncrypter.generateKeyPair();
        appForgeConfig.setRsaPrivateKey(keys.get("privateKey"));
        String encrypted = RsaEncrypter.encrypt("secret", java.util.Objects.requireNonNull(keys.get("publicKey")));

        String result = loginService.decryptPassword(encrypted);

        assertEquals("secret", result);
    }

    /**
     * A password the server cannot decrypt is answered exactly like a wrong password. A distinct "cannot decrypt" code
     * tells an attacker which ciphertexts are well-formed — the oracle behind padding attacks.
     */
    @Test
    void decryptPassword_ProdUndecryptable_IsAWrongPassword() throws Exception {
        when(environment.matchesProfiles("prod")).thenReturn(true);
        appForgeConfig.setRsaPrivateKey(RsaEncrypter.generateKeyPair().get("privateKey"));

        AdminAuthException e = assertThrows(AdminAuthException.class, () -> loginService.decryptPassword("bm90LWEtY2lwaGVy"));

        assertEquals(com.lesofn.archforge.infrastructure.auth.errors.AdminAuthErrorCode.USERNAME_PASSWORD_ERROR.getCode(), e
                .getErrorInfo().getCode());
    }

    @Test
    void decryptPassword_StagingUndecryptable_IsAWrongPassword() throws Exception {
        when(environment.matchesProfiles("staging")).thenReturn(true);
        appForgeConfig.setRsaPrivateKey(RsaEncrypter.generateKeyPair().get("privateKey"));

        AdminAuthException e = assertThrows(AdminAuthException.class, () -> loginService.decryptPassword("bm90LWEtY2lwaGVy"));

        assertEquals(com.lesofn.archforge.infrastructure.auth.errors.AdminAuthErrorCode.USERNAME_PASSWORD_ERROR.getCode(), e
                .getErrorInfo().getCode());
    }

    /** Login clients get the public key of the configured private key, so they can encrypt for it. */
    @Test
    void getConfig_OffersThePublicKeyOfTheConfiguredPrivateKey() throws Exception {
        Map<String, String> keys = RsaEncrypter.generateKeyPair();
        appForgeConfig.setRsaPrivateKey(keys.get("privateKey"));

        assertEquals(keys.get("publicKey"), loginService.getConfig().getRsaPublicKey());
    }

    @Test
    void getConfig_WithoutAPrivateKeyOffersNoKey() {
        appForgeConfig.setRsaPrivateKey(null);

        assertNull(loginService.getConfig().getRsaPublicKey());
    }

    @Test
    void decryptPassword_ProdInvalidInput_ThrowsBadCredentialsException() {
        when(environment.matchesProfiles("prod")).thenReturn(true);

        assertThrows(AdminAuthException.class, () -> loginService.decryptPassword("notEncrypted"));
    }
}
