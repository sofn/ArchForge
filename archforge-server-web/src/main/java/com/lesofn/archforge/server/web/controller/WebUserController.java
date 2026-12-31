package com.lesofn.archforge.server.web.controller;

import com.lesofn.archforge.infrastructure.auth.service.UserSessionRevoker;
import com.lesofn.archforge.infrastructure.auth.service.SessionTokenCoordinator;
import com.lesofn.archforge.infrastructure.auth.LoginContext;
import com.lesofn.archforge.server.web.dto.WebChangePasswordRequest;
import com.lesofn.archforge.server.web.dto.WebUserProfileResponse;
import com.lesofn.archforge.server.web.dto.WebUserProfileUpdateRequest;
import org.springframework.web.bind.annotation.PutMapping;
import com.lesofn.archforge.user.api.domain.SysUser;
import com.lesofn.archforge.user.api.service.SysUserService;
import org.springframework.security.crypto.password.PasswordEncoder;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/web/user")
@RequiredArgsConstructor
public class WebUserController {

    private final SysUserService sysUserService;
    private final PasswordEncoder passwordEncoderPort;
    private final UserSessionRevoker userSessionRevoker;
    private final SessionTokenCoordinator coordinator;
    private final com.lesofn.archforge.infrastructure.auth.PasswordLifecyclePolicy passwordLifecyclePolicy;

    @GetMapping("/profile")
    public WebUserProfileResponse profile() {
        SysUser user = sysUserService.findById(java.util.Objects.requireNonNull(LoginContext.getWebUserId()))
                .orElseThrow(() -> new com.lesofn.archforge.user.api.errors.AdminUserException("用户不存在"));
        return WebUserProfileResponse.builder()
                .passwordChangeRequired(passwordLifecyclePolicy.requiresChange(user.isPasswordChangeRequired(),
                        user.getPasswordChangedAt()))
                .userId(user.getUserId())
                .username(user.getUsername())
                .nickname(user.getNickname())
                .avatar(user.getAvatar())
                .build();
    }

    @PutMapping("/profile")
    public Boolean updateProfile(@RequestBody @Valid WebUserProfileUpdateRequest request) {
        sysUserService.updateOwnProfile(java.util.Objects.requireNonNull(LoginContext.getWebUserId()),
                request.getNickname(), request.getAvatar());
        return true;
    }

    @PostMapping("/change-password")
    public Boolean changePassword(@RequestBody @Valid WebChangePasswordRequest request) {
        // the same rule as registration and reset
        WebAuthController.validatePassword(request.getNewPassword(), request.getConfirmPassword());
        Long userId = java.util.Objects.requireNonNull(LoginContext.getWebUserId());
        return coordinator.withUserLock(userId, () -> {
            SysUser user = sysUserService.findById(userId)
                    .orElseThrow(() -> new com.lesofn.archforge.user.api.errors.AdminUserException("用户不存在"));
            if (!passwordEncoderPort.matches(request.getOldPassword(), user.getPassword())) {
                throw new com.lesofn.archforge.user.api.errors.AdminUserException("旧密码错误");
            }
            if (passwordEncoderPort.matches(request.getNewPassword(), user.getPassword())) {
                throw new com.lesofn.archforge.server.web.errors.WebAuthException(com.lesofn.archforge.server.web.errors.WebAuthErrorCode.PASSWORD_UNCHANGED);
            }
            String encoded = passwordEncoderPort.encode(request.getNewPassword());
            sysUserService.updatePassword(user.getUserId(), encoded);
            // every session goes, this one included: the client logs in again with the new password
            userSessionRevoker.revokeAll(user.getUserId());
            return true;
        });
    }

}
