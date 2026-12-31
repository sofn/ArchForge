package com.lesofn.archforge.server.admin.controller.auth;

import com.lesofn.archforge.infrastructure.annotation.RateLimit;
import com.lesofn.archforge.infrastructure.auth.LoginContext;
import com.lesofn.archforge.common.auth.SystemLoginUser;
import com.lesofn.archforge.common.auth.RoleInfo;
import com.lesofn.archforge.server.admin.dto.CaptchaResponse;
import com.lesofn.archforge.server.admin.dto.CurrentLoginUserResponse;
import com.lesofn.archforge.server.admin.dto.LoginConfigResponse;
import com.lesofn.archforge.server.admin.dto.LoginRequest;
import com.lesofn.archforge.server.admin.dto.LoginResponse;
import com.lesofn.archforge.server.admin.dto.RefreshTokenRequest;
import com.lesofn.archforge.server.admin.dto.RefreshTokenResponse;
import com.lesofn.archforge.server.admin.dto.UserResponse;
import com.lesofn.archforge.server.admin.service.login.LoginService;
import com.lesofn.archforge.server.admin.service.login.TokenService;
import com.lesofn.archforge.server.admin.service.user.AdminUserService;
import com.lesofn.archforge.user.api.menu.SysMenuService;
import com.lesofn.archforge.user.api.menu.dto.RouterDTO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import cn.dev33.satoken.annotation.SaCheckLogin;
import com.lesofn.archforge.infrastructure.auth.stp.StpAdminUtil;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 认证控制器 - 登录相关接口
 *
 * @author lesofn
 */
@Slf4j
@Tag(name = "登录API", description = "登录相关接口")
@RestController
@RequiredArgsConstructor
@RequestMapping("/admin/auth")
public class LoginController {

    private static final DateTimeFormatter EXPIRES_FORMATTER = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss");

    private final LoginService loginService;
    private final AdminUserService userService;
    private final SysMenuService menuService;
    private final TokenService tokenService;
    private final com.lesofn.archforge.server.admin.service.login.PasswordLifecycleGuard passwordLifecycleGuard;

    /**
     * 获取系统的内置配置
     *
     * @return 配置信息
     */
    @Operation(summary = "获取系统配置")
    @GetMapping("/getConfig")
    public LoginConfigResponse getConfig() { return loginService.getConfig(); }

    /** 生成验证码 */
    @GetMapping("/captchaImage")
    public CaptchaResponse getCaptchaImg() { return loginService.generateCaptchaImg(); }

    /**
     * 登录方法
     *
     * @param loginCommand 登录信息
     * @return 结果
     */
    @Operation(summary = "登录")
    @PostMapping("/login")
    @RateLimit(key = "login", time = 60, maxCount = 5, limitType = RateLimit.LimitType.IP)
    public LoginResponse login(
            @Parameter(description = "登录信息", required = true) @RequestBody @Valid LoginRequest loginCommand) {
        return loginResponse(loginService.login(loginCommand));
    }

    @Operation(summary = "完成管理员双重验证")
    @PostMapping("/totp/verify")
    @RateLimit(key = "admin-totp-verify", time = 60, maxCount = 5, limitType = RateLimit.LimitType.IP)
    public LoginResponse verifyTotp(
            @RequestBody @Valid com.lesofn.archforge.server.admin.dto.request.TotpVerifyRequest request) {
        return loginResponse(loginService.verifyTotp(request));
    }

    private LoginResponse loginResponse(LoginService.LoginResult result) {
        if (result.getChallengeId() != null) {
            LoginResponse response = new LoginResponse();
            response.setTotpRequired(true);
            response.setChallengeId(result.getChallengeId());
            response.setPasswordChangeRequired(result.getLoginUser().isPasswordChangeRequired());
            response.setRoles(List.of());
            response.setPermissions(List.of());
            return response;
        }
        SystemLoginUser user = result.getLoginUser();
        return buildLoginResponse(result.getToken(), result.getRefreshToken(), user, userService.getLoginUserInfo(user));
    }

    @Operation(summary = "退出登录")
    @SaCheckLogin(type = StpAdminUtil.TYPE)
    @PostMapping("/logout")
    public Boolean logout(@RequestBody(required = false) RefreshTokenRequest command) {
        if (command != null && command.getRefreshToken() != null && !command.getRefreshToken().isBlank()) {
            tokenService.removeRefreshToken(command.getRefreshToken());
        }
        StpAdminUtil.logout();
        return true;
    }

    /**
     * 刷新令牌
     *
     * @param command 刷新令牌请求
     * @return 新的令牌信息
     */
    @Operation(summary = "刷新令牌")
    @PostMapping("/refresh-token")
    public RefreshTokenResponse refreshToken(@RequestBody @Valid RefreshTokenRequest command) {
        TokenService.TokenPair tokens = tokenService.rotateRefreshToken(command.getRefreshToken());
        String newAccessToken = tokens.accessToken();
        String newRefreshToken = tokens.refreshToken();

        RefreshTokenResponse responseDTO = new RefreshTokenResponse();
        responseDTO.setAccessToken(newAccessToken);
        responseDTO.setRefreshToken(newRefreshToken);
        responseDTO.setExpires(calculateExpires());
        return responseDTO;
    }

    /**
     * 获取用户信息
     *
     * @return 用户信息
     */
    @Operation(summary = "获取当前登录用户信息")
    @SaCheckLogin(type = StpAdminUtil.TYPE)
    @GetMapping("/getLoginUserInfo")
    public CurrentLoginUserResponse getLoginUserInfo() {
        SystemLoginUser loginUser = LoginContext.getAdminUser();
        CurrentLoginUserResponse response = userService.getLoginUserInfo(loginUser);
        response.setPasswordChangeRequired(passwordLifecycleGuard.requiresChange(loginUser.getUserId()));
        return response;
    }

    /**
     * 获取路由信息
     *
     * @return 路由信息
     */
    @Operation(summary = "获取用户对应的菜单路由", description = "用于动态生成路由")
    @SaCheckLogin(type = StpAdminUtil.TYPE)
    @GetMapping("/getRouters")
    public List<RouterDTO> getRouters() {
        SystemLoginUser loginUser = LoginContext.getAdminUser();
        return menuService.getRouterTree(loginUser);
    }

    /**
     * 获取异步路由信息（兼容vue-pure-admin前端）
     *
     * @return 路由信息
     */
    @Operation(summary = "获取异步路由", description = "兼容vue-pure-admin前端的路由获取接口")
    @SaCheckLogin(type = StpAdminUtil.TYPE)
    @GetMapping("/get-async-routes")
    public List<RouterDTO> getAsyncRoutes() {
        SystemLoginUser loginUser = LoginContext.getAdminUser();
        return menuService.getRouterTree(loginUser);
    }

    /** 构建登录响应DTO */
    private LoginResponse buildLoginResponse(
            @org.jspecify.annotations.Nullable String accessToken,
            @org.jspecify.annotations.Nullable String refreshToken,
            SystemLoginUser loginUser,
            CurrentLoginUserResponse currentUserResponse) {
        LoginResponse responseDTO = new LoginResponse();
        responseDTO.setPasswordChangeRequired(loginUser.isPasswordChangeRequired());
        responseDTO.setAccessToken(accessToken);
        responseDTO.setRefreshToken(refreshToken);
        responseDTO.setExpires(calculateExpires());

        // 用户基本信息
        UserResponse userInfo = currentUserResponse.getUserInfo();
        if (userInfo != null) {
            responseDTO.setAvatar(userInfo.getAvatar());
            responseDTO.setUsername(userInfo.getUsername());
            responseDTO.setNickname(userInfo.getNickname());
        } else {
            responseDTO.setUsername(loginUser.getUsername());
        }

        // 角色信息
        List<String> roles = new ArrayList<>();
        if (loginUser.isAdmin()) {
            roles.add(RoleInfo.ADMIN_ROLE_KEY);
        } else {
            RoleInfo roleInfo = loginUser.getRoleInfo();
            if (roleInfo != null && roleInfo.getRoleKey() != null) {
                roles.add(roleInfo.getRoleKey());
            }
        }
        responseDTO.setRoles(roles);

        // 权限信息
        if (loginUser.isAdmin()) {
            responseDTO.setPermissions(Collections.singletonList(RoleInfo.ALL_PERMISSIONS));
        } else {
            Set<String> permissionSet = currentUserResponse.getPermissions();
            if (permissionSet != null) {
                responseDTO.setPermissions(new ArrayList<>(permissionSet));
            } else {
                responseDTO.setPermissions(Collections.emptyList());
            }
        }

        return responseDTO;
    }

    /** 计算过期时间字符串 */
    private String calculateExpires() {
        long expireSeconds = StpAdminUtil.getTokenTimeout();
        if (expireSeconds <= 0) {
            expireSeconds = tokenService.getExpireSeconds();
        }
        Instant expireInstant = Instant.now().plusSeconds(expireSeconds);
        return EXPIRES_FORMATTER.format(
                expireInstant.atZone(ZoneId.systemDefault()).toLocalDateTime());
    }
}
