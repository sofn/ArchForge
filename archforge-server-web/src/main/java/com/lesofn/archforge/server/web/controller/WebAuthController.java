package com.lesofn.archforge.server.web.controller;

import com.lesofn.archforge.infrastructure.auth.service.UserSessionRevoker;
import com.lesofn.archforge.infrastructure.annotation.RateLimit;
import com.lesofn.archforge.infrastructure.auth.stp.LoginSessionKeys;
import com.lesofn.archforge.infrastructure.auth.stp.StpWebUtil;
import com.lesofn.archforge.server.web.service.RegistrationPolicy;
import com.lesofn.archforge.server.web.dto.WebLoginRequest;
import com.lesofn.archforge.server.web.dto.WebLoginResponse;
import com.lesofn.archforge.server.web.dto.WebLogoutRequest;
import com.lesofn.archforge.server.web.dto.WebRefreshTokenRequest;
import com.lesofn.archforge.server.web.dto.WebRegisterRequest;
import com.lesofn.archforge.server.web.dto.WebResetPasswordRequest;
import com.lesofn.archforge.server.web.dto.WebSendVerificationCodeRequest;
import com.lesofn.archforge.server.web.errors.WebAuthErrorCode;
import com.lesofn.archforge.server.web.errors.WebAuthException;
import com.lesofn.archforge.server.web.service.VerificationCodePurpose;
import com.lesofn.archforge.server.web.service.VerificationCodeService;
import com.lesofn.archforge.server.web.service.WebRefreshTokenService;
import com.lesofn.archforge.user.api.domain.SysUser;
import com.lesofn.archforge.user.api.errors.AdminUserException;
import com.lesofn.archforge.user.api.service.SysUserService;
import jakarta.validation.Valid;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/web")
@RequiredArgsConstructor
public class WebAuthController {

    private static final DateTimeFormatter EXPIRES_FORMATTER = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss");
    private static final String GENERIC_LOGIN_FAILURE = "用户名或密码错误";
    private static final Pattern PASSWORD_PATTERN = Pattern.compile("^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d).{8,}$");
    private static final int USERNAME_MAX_LENGTH = 64;
    private static final int NICKNAME_MAX_LENGTH = 32;
    private static final int MAX_USERNAME_GENERATION_ATTEMPTS = 10;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final SysUserService sysUserService;
    private final PasswordEncoder passwordEncoderPort;
    private final WebRefreshTokenService webRefreshTokenService;
    private final UserSessionRevoker userSessionRevoker;
    private final VerificationCodeService verificationCodeService;
    private final RegistrationPolicy registrationPolicy;
    private final com.lesofn.archforge.infrastructure.auth.PasswordLifecyclePolicy passwordLifecyclePolicy;

    @PostMapping("/login")
    @RateLimit(key = "web-login", time = 60, maxCount = 5, limitType = RateLimit.LimitType.IP)
    public WebLoginResponse login(@RequestBody @Valid WebLoginRequest request) {
        SysUser user = sysUserService.findByUsername(request.getUsername())
                .or(() -> sysUserService.findByEmail(request.getUsername()))
                .orElseThrow(() -> new AdminUserException(GENERIC_LOGIN_FAILURE));
        return webRefreshTokenService.withUserLock(user.getUserId(), () -> {
            SysUser current = sysUserService.findById(user.getUserId())
                    .orElseThrow(() -> new AdminUserException(GENERIC_LOGIN_FAILURE));
            if (!current.canLogin() || !passwordEncoderPort.matches(request.getPassword(), current.getPassword())) {
                throw new AdminUserException(GENERIC_LOGIN_FAILURE);
            }
            return issueTokens(current);
        });
    }

    @PostMapping("/refresh-token")
    public WebLoginResponse refreshToken(@RequestBody @Valid WebRefreshTokenRequest request) {
        return webRefreshTokenService.withRefreshToken(request.getRefreshToken(), userId -> {
            SysUser user = sysUserService.findById(userId)
                    .orElseThrow(() -> new AdminUserException(GENERIC_LOGIN_FAILURE));
            if (!user.canLogin()) {
                throw new AdminUserException(GENERIC_LOGIN_FAILURE);
            }
            if (passwordLifecyclePolicy.requiresChange(user.isPasswordChangeRequired(), user.getPasswordChangedAt())) {
                throw new WebAuthException(WebAuthErrorCode.PASSWORD_CHANGE_REQUIRED);
            }
            return issueTokens(user);
        });
    }

    private WebLoginResponse issueTokens(SysUser user) {
        writeLoginSession(user);
        return buildLoginResponse(user, StpWebUtil.getTokenValue(), StpWebUtil.getTokenName(),
                StpWebUtil.getTokenTimeout(), webRefreshTokenService.createRefreshToken(user.getUserId()));
    }

    @PostMapping("/logout")
    public Boolean logout(@RequestBody(required = false) WebLogoutRequest request) {
        if (request != null && request.getRefreshToken() != null && !request.getRefreshToken().isBlank()) {
            webRefreshTokenService.removeRefreshToken(request.getRefreshToken());
        }
        StpWebUtil.logout();
        return true;
    }

    @PostMapping("/verification-code/send")
    @RateLimit(key = "web-verification-code", time = 60, maxCount = 5, limitType = RateLimit.LimitType.IP)
    public Boolean sendVerificationCode(@RequestBody @Valid WebSendVerificationCodeRequest request) {
        VerificationCodePurpose purpose = parsePurpose(request.getPurpose());
        if (purpose == VerificationCodePurpose.REGISTER) {
            registrationPolicy.requireEnabled();
        }
        if (purpose == VerificationCodePurpose.REGISTER && sysUserService.existsByEmail(request.getEmail())) {
            throw new WebAuthException(WebAuthErrorCode.EMAIL_ALREADY_REGISTERED);
        }
        if (purpose == VerificationCodePurpose.RESET_PASSWORD && !sysUserService.existsByEmail(request.getEmail())) {
            // same answer as for a registered address, no mail: the endpoint must not list who is a customer
            return true;
        }
        return verificationCodeService.send(request.getEmail(), purpose);
    }

    @PostMapping("/register")
    @RateLimit(key = "web-register", time = 60, maxCount = 10, limitType = RateLimit.LimitType.IP)
    public WebLoginResponse register(@RequestBody @Valid WebRegisterRequest request) {
        registrationPolicy.requireEnabled();
        validatePassword(request.getPassword(), request.getConfirmPassword());
        verificationCodeService.verify(request.getEmail(), request.getCode(), VerificationCodePurpose.REGISTER);

        if (sysUserService.existsByEmail(request.getEmail())) {
            throw new WebAuthException(WebAuthErrorCode.EMAIL_ALREADY_REGISTERED);
        }

        SysUser user = createUserFromRequest(request);
        SysUser savedUser = sysUserService.create(user);

        return webRefreshTokenService.withUserLock(savedUser.getUserId(), () -> {
            SysUser current = sysUserService.findById(savedUser.getUserId())
                    .orElseThrow(() -> new AdminUserException(GENERIC_LOGIN_FAILURE));
            if (!current.canLogin() || !passwordEncoderPort.matches(request.getPassword(), current.getPassword())) {
                throw new AdminUserException(GENERIC_LOGIN_FAILURE);
            }
            return issueTokens(current);
        });
    }

    @PostMapping("/forgot-password")
    @RateLimit(key = "web-forgot-password", time = 60, maxCount = 5, limitType = RateLimit.LimitType.IP)
    public Boolean forgotPassword(@RequestBody @Valid WebSendVerificationCodeRequest request) {
        if (!sysUserService.existsByEmail(request.getEmail())) {
            return true;
        }
        return verificationCodeService.send(request.getEmail(), VerificationCodePurpose.RESET_PASSWORD);
    }

    @PostMapping("/reset-password")
    @RateLimit(key = "web-reset-password", time = 60, maxCount = 10, limitType = RateLimit.LimitType.IP)
    public Boolean resetPassword(@RequestBody @Valid WebResetPasswordRequest request) {
        validatePassword(request.getNewPassword(), request.getConfirmPassword());
        verificationCodeService.verify(request.getEmail(), request.getCode(), VerificationCodePurpose.RESET_PASSWORD);

        SysUser user = sysUserService.findByEmail(request.getEmail())
                .orElseThrow(() -> new WebAuthException(WebAuthErrorCode.EMAIL_NOT_REGISTERED));
        return webRefreshTokenService.withUserLock(user.getUserId(), () -> {
            String encodedPassword = passwordEncoderPort.encode(request.getNewPassword());
            sysUserService.updatePassword(user.getUserId(), encodedPassword);
            userSessionRevoker.revokeAll(user.getUserId());
            return true;
        });
    }

    private VerificationCodePurpose parsePurpose(String purpose) {
        if (purpose == null || purpose.isBlank()) {
            throw new WebAuthException("验证码用途错误");
        }
        try {
            return VerificationCodePurpose.valueOf(purpose.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new WebAuthException("验证码用途错误");
        }
    }

    static void validatePassword(String password, String confirmPassword) {
        if (password == null || !PASSWORD_PATTERN.matcher(password).matches()) {
            throw new WebAuthException(WebAuthErrorCode.PASSWORD_WEAK);
        }
        if (!password.equals(confirmPassword)) {
            throw new WebAuthException(WebAuthErrorCode.PASSWORD_MISMATCH);
        }
    }

    private SysUser createUserFromRequest(WebRegisterRequest request) {
        String username = generateUsername(request.getEmail());
        String nickname = username.length() > NICKNAME_MAX_LENGTH ? username.substring(0, NICKNAME_MAX_LENGTH) : username;

        SysUser user = new SysUser();
        user.setUsername(username);
        user.setNickname(nickname);
        user.setEmail(request.getEmail());
        String encodedPassword = passwordEncoderPort.encode(request.getPassword());
        user.prepareForCreate(encodedPassword);
        // Self-registration establishes the password chosen by its owner, unlike an administrator-created account.
        user.changePassword(encodedPassword);
        return user;
    }

    String generateUsername(String email) {
        int atIndex = email.indexOf('@');
        // the local part may hold characters a username may not ("+"), or be a single letter
        String base = (atIndex > 0 ? email.substring(0, atIndex) : email).replaceAll("[^a-zA-Z0-9_.-]", "_");
        if (base.length() < 2) {
            base = base + "_";
        }
        if (base.length() > USERNAME_MAX_LENGTH) {
            base = base.substring(0, USERNAME_MAX_LENGTH);
        }

        String username = base;
        for (int attempt = 0; attempt < MAX_USERNAME_GENERATION_ATTEMPTS; attempt++) {
            if (!sysUserService.existsByUsername(username)) {
                return username;
            }
            String suffix = String.valueOf(1000 + SECURE_RANDOM.nextInt(9000));
            int maxBaseLength = USERNAME_MAX_LENGTH - suffix.length();
            String adjustedBase = base.length() > maxBaseLength ? base.substring(0, maxBaseLength) : base;
            username = adjustedBase + suffix;
        }
        throw new WebAuthException("无法生成唯一用户名，请稍后重试");
    }

    private void writeLoginSession(SysUser user) {
        StpWebUtil.login(user.getUserId());
        StpWebUtil.getSession().set(LoginSessionKeys.USERNAME, user.getUsername());
        StpWebUtil.getSession().set("nickname", user.getNickname());
    }

    private WebLoginResponse buildLoginResponse(
            SysUser user, String accessToken, String tokenName, long timeout, String refreshToken) {
        String expires = EXPIRES_FORMATTER.format(
                Instant.now().plusSeconds(timeout)
                        .atZone(ZoneId.systemDefault())
                        .toLocalDateTime());

        return WebLoginResponse.builder()
                .passwordChangeRequired(passwordLifecyclePolicy.requiresChange(user.isPasswordChangeRequired(),
                        user.getPasswordChangedAt()))
                .userId(user.getUserId())
                .username(user.getUsername())
                .nickname(user.getNickname())
                .avatar(user.getAvatar())
                .accessToken(accessToken)
                .tokenName(tokenName)
                .refreshToken(refreshToken)
                .expires(expires)
                .build();
    }
}
