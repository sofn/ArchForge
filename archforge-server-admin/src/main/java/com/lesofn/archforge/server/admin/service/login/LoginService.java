package com.lesofn.archforge.server.admin.service.login;

import static com.lesofn.archforge.infrastructure.auth.errors.AdminAuthErrorCode.*;

import com.google.code.kaptcha.Producer;
import com.google.common.base.Splitter;
import com.lesofn.archforge.common.auth.SystemLoginUser;
import com.lesofn.archforge.common.dictionary.EnumDictionaryRegistry;
import com.lesofn.archforge.common.encrypt.RsaEncrypter;
import com.lesofn.archforge.common.utils.UserAgentUtil;
import com.lesofn.archforge.common.utils.ip.IpRegionUtil;
import com.lesofn.archforge.infrastructure.auth.errors.AdminAuthException;
import com.lesofn.archforge.infrastructure.auth.service.LoginAttemptService;
import com.lesofn.archforge.infrastructure.config.ArchForgeProperties;
import com.lesofn.archforge.infrastructure.config.CaptchaType;
import com.lesofn.archforge.infrastructure.frame.context.ScopedValueContext;
import com.lesofn.archforge.server.admin.dto.CaptchaResponse;
import com.lesofn.archforge.server.admin.dto.LoginConfigResponse;
import com.lesofn.archforge.server.admin.dto.LoginRequest;
import com.lesofn.archforge.server.admin.service.cache.RedisCacheService;
import com.lesofn.archforge.user.api.errors.AdminUserException;
import com.lesofn.archforge.user.api.domain.SysLoginLog;
import com.lesofn.archforge.user.api.service.SysLoginLogService;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import javax.imageio.ImageIO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.codec.binary.Base64;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.jspecify.annotations.Nullable;

/**
 * 登录服务
 *
 * @author sofn
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LoginService {

    private final AdminLoginUserFactory adminLoginUserFactory;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokenService;
    private final com.lesofn.archforge.server.admin.service.user.TotpService totpService;
    private final RedisCacheService redisCacheService;
    private final LoginAttemptService loginAttemptService;
    private final SysLoginLogService loginLogService;
    private final ArchForgeProperties appForgeConfig;
    private final Environment environment;
    private final EnumDictionaryRegistry enumDictionaryRegistry;

    @Resource(name = "captchaProducer")
    private Producer captchaProducer;

    @Resource(name = "captchaProducerMath")
    private Producer captchaProducerMath;

    /**
     * 登录验证
     *
     * @param loginCommand 登录参数
     * @return LoginResult 包含token和用户信息
     */
    public LoginResult login(LoginRequest loginCommand) {
        try {
            // 登录失败锁定检查
            loginAttemptService.checkNotLocked(loginCommand.getUsername());

            // 验证码校验
            validateCaptcha(loginCommand.getCaptchaCodeKey(), loginCommand.getCaptchaCode());

            String decryptedPassword;
            try {
                decryptedPassword = decryptPassword(loginCommand.getPassword());
            } catch (AdminAuthException undecryptable) {
                // counted like a wrong password, so the two cannot be told apart by the lockout either
                loginAttemptService.recordFailure(loginCommand.getUsername());
                throw undecryptable;
            }
            SystemLoginUser loginUser = adminLoginUserFactory.load(loginCommand.getUsername());
            return tokenService.withUserLock(loginUser.getUserId(), () -> {
                // Re-read credentials under the shared lock: a reset may have completed after the first lookup.
                SystemLoginUser currentUser = adminLoginUserFactory.load(loginCommand.getUsername());
                loginAttemptService.checkNotLocked(currentUser.getUsername());
                if (!passwordEncoder.matches(decryptedPassword, currentUser.getPassword())) {
                    loginAttemptService.recordFailure(loginCommand.getUsername());
                    throw new AdminAuthException(USERNAME_PASSWORD_ERROR);
                }
                if (totpService.requiresChallenge(currentUser.getUserId())) {
                    return new LoginResult(null, currentUser, null, totpService.createChallenge(currentUser.getUserId()));
                }
                String token = tokenService.createTokenAndPutUserInCache(currentUser);
                String refreshToken = tokenService.createRefreshToken(currentUser);
                loginAttemptService.clearAttempts(currentUser.getUsername());
                recordLoginLog(currentUser, 1, "登录成功");
                return new LoginResult(token, currentUser, refreshToken);
            });
        } catch (AdminAuthException e) {
            log.info("用户[{}]登录失败：{}", loginCommand.getUsername(), e.getMessage());
            recordLoginLog(loginCommand.getUsername(), 0, "登录失败");
            throw e;
        } catch (AdminUserException e) {
            // unknown, disabled or role-less account: answered like a wrong password, so the login is no account oracle
            log.info("用户[{}]登录失败：{}", loginCommand.getUsername(), e.getMessage());
            loginAttemptService.recordFailure(loginCommand.getUsername());
            recordLoginLog(loginCommand.getUsername(), 0, "登录失败");
            throw new AdminAuthException(USERNAME_PASSWORD_ERROR);
        } catch (Exception e) {
            log.error("用户[{}]登录失败", loginCommand.getUsername(), e);
            loginAttemptService.recordFailure(loginCommand.getUsername());
            recordLoginLog(loginCommand.getUsername(), 0, "登录失败");
            throw new AdminAuthException(LOGIN_ERROR);
        }
    }

    public LoginResult verifyTotp(com.lesofn.archforge.server.admin.dto.request.TotpVerifyRequest request) {
        return totpService.verifyChallenge(request.getChallengeId(), request.getCode(), request.getRecoveryCode(), userId -> {
            SystemLoginUser user = adminLoginUserFactory.loadByUserId(userId);
            String token = tokenService.createTokenAndPutUserInCache(user);
            String refresh = tokenService.createRefreshToken(user);
            loginAttemptService.clearAttempts(user.getUsername());
            recordLoginLog(user, 1, "登录成功");
            return new LoginResult(token, user, refresh);
        });
    }

    /** 登录结果封装类 */
    public static class LoginResult {
        private final @Nullable String token;
        private final SystemLoginUser loginUser;
        private final @Nullable String refreshToken;
        private final @Nullable String challengeId;

        public LoginResult(String token, SystemLoginUser loginUser, String refreshToken) {
            this(token, loginUser, refreshToken, null);
        }

        public LoginResult(@Nullable String token, SystemLoginUser loginUser, @Nullable String refreshToken,
                @Nullable String challengeId) {
            this.token = token;
            this.loginUser = loginUser;
            this.refreshToken = refreshToken;
            this.challengeId = challengeId;
        }

        public @Nullable String getToken() { return token; }

        public @Nullable String getRefreshToken() { return refreshToken; }

        public @Nullable String getChallengeId() { return challengeId; }

        public SystemLoginUser getLoginUser() { return loginUser; }
    }

    private void recordLoginLog(SystemLoginUser loginUser, int status, String behavior) {
        SysLoginLog loginLog = new SysLoginLog();
        loginLog.setUsername(loginUser.getUsername());
        loginLog.setStatus(status);
        loginLog.setBehavior(behavior);
        if (loginUser.getLoginInfo() != null) {
            loginLog.setIp(loginUser.getLoginInfo().getIpAddress());
            loginLog.setAddress(loginUser.getLoginInfo().getLocation());
            loginLog.setSystemName(loginUser.getLoginInfo().getOperationSystem());
            loginLog.setBrowser(loginUser.getLoginInfo().getBrowser());
        } else {
            fillLoginLogFromRequest(loginLog);
        }
        loginLog.setLoginTime(LocalDateTime.now(ZoneId.systemDefault()));
        saveLoginLog(loginLog);
    }

    private void recordLoginLog(String username, int status, String behavior) {
        SysLoginLog loginLog = new SysLoginLog();
        loginLog.setUsername(username);
        loginLog.setStatus(status);
        loginLog.setBehavior(behavior);
        fillLoginLogFromRequest(loginLog);
        loginLog.setLoginTime(LocalDateTime.now(ZoneId.systemDefault()));
        saveLoginLog(loginLog);
    }

    private void fillLoginLogFromRequest(SysLoginLog loginLog) {
        HttpServletRequest request = ScopedValueContext.getServletRequest();
        String ip = ScopedValueContext.getClientIp();
        UserAgentUtil.AgentInfo userAgent = UserAgentUtil.parse(request == null ? "" : request.getHeader("User-Agent"));
        loginLog.setIp(ip);
        loginLog.setAddress(IpRegionUtil.getBriefLocationByIp(ip));
        loginLog.setSystemName(userAgent.operatingSystem());
        loginLog.setBrowser(userAgent.browser());
    }

    private void saveLoginLog(SysLoginLog loginLog) {
        try {
            loginLogService.create(loginLog);
        } catch (Exception ex) {
            log.warn("Failed to save login log", ex);
        }
    }

    private void validateCaptcha(String uuid, String code) {
        if (!appForgeConfig.getCaptcha().isEnabled()) {
            return;
        }

        if (!StringUtils.hasText(code)) {
            throw new AdminAuthException(CAPTCHA_REQUIRED);
        }
        if (!StringUtils.hasText(uuid)) {
            throw new AdminAuthException(CAPTCHA_EXPIRED);
        }

        Object cacheCode = redisCacheService.getCaptchaCache().get(uuid);
        redisCacheService.getCaptchaCache().delete(uuid);

        if (cacheCode == null) {
            throw new AdminAuthException(CAPTCHA_EXPIRED);
        }

        String verifyCode = String.valueOf(cacheCode);
        if (!code.equalsIgnoreCase(verifyCode)) {
            throw new AdminAuthException(CAPTCHA_ERROR);
        }
    }

    /**
     * 生成验证码
     *
     * @return 验证码信息
     */
    public CaptchaResponse generateCaptchaImg() {
        if (!appForgeConfig.getCaptcha().isEnabled()) {
            return new CaptchaResponse(false, "", "");
        }

        // 生成验证码
        String uuid = UUID.randomUUID().toString().replace("-", "");

        String expression;
        String answer;
        BufferedImage image;

        // 根据验证码类型选择对应的实现
        CaptchaType captchaType = appForgeConfig.getCaptchaType();
        if (captchaType == CaptchaType.MATH) {
            String capText = captchaProducerMath.createText();
            List<String> expressionAndAnswer = Splitter.on('@').splitToList(capText);
            expression = expressionAndAnswer.get(0);
            answer = expressionAndAnswer.get(1);
            image = captchaProducerMath.createImage(expression);
        } else {
            // 默认使用字符验证码
            expression = answer = captchaProducer.createText();
            image = captchaProducer.createImage(expression);
        }

        // 保存验证码信息（保存答案）
        redisCacheService.getCaptchaCache().set(uuid, answer);

        // 转换流信息写出
        try {
            ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
            ImageIO.write(image, "jpg", outputStream);
            String base64 = Base64.encodeBase64String(outputStream.toByteArray());
            return new CaptchaResponse(appForgeConfig.getCaptcha().isEnabled(), uuid, base64);
        } catch (Exception e) {
            log.error("生成验证码异常", e);
            throw new AdminAuthException(CAPTCHA_GENERATE_ERROR);
        }
    }

    /**
     * 获取系统配置
     *
     * @return 配置信息
     */
    public LoginConfigResponse getConfig() {
        LoginConfigResponse configDTO = new LoginConfigResponse();
        boolean isCaptchaOn = appForgeConfig.getCaptcha().isEnabled();
        configDTO.setIsCaptchaOn(isCaptchaOn);
        configDTO.setDesignerEnabled(Boolean.TRUE.equals(environment.getProperty("arch-forge.designer.enabled", Boolean.class,
                false)));
        configDTO.setDictionary(enumDictionaryRegistry.asDictionaryDataMap());
        configDTO.setRsaPublicKey(rsaPublicKey());
        return configDTO;
    }

    /** Public key of the configured private key, for login clients; null when none is configured or it is unusable. */
    private @Nullable String rsaPublicKey() {
        String privateKey = appForgeConfig.getRsaPrivateKey();
        if (privateKey == null || privateKey.isBlank()) {
            return null;
        }
        try {
            return RsaEncrypter.publicKeyOf(privateKey);
        } catch (Exception e) {
            log.warn("arch-forge.rsa-private-key is not a usable RSA private key: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 解密密码（RSA-OAEP / SHA-256，与浏览器 WebCrypto 的 RSA-OAEP 一致）。生产与预发布（prod / staging）环境解不开即按
     * "用户名或密码错误"拒绝——单独的"解密失败"错误码会告诉攻击者哪些密文格式正确；本地开发/测试环境保留明文回退。
     *
     * @param encryptedPassword RSA 加密后的密码或明文密码
     * @return 解密后的密码
     */
    public String decryptPassword(String encryptedPassword) {
        return AdminPasswordTransport.decrypt(encryptedPassword, appForgeConfig, environment);
    }
}
