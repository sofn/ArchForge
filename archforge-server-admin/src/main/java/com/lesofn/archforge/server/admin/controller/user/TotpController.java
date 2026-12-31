package com.lesofn.archforge.server.admin.controller.user;

import cn.dev33.satoken.annotation.SaCheckLogin;
import com.lesofn.archforge.infrastructure.annotation.RateLimit;
import com.lesofn.archforge.infrastructure.auth.stp.StpAdminUtil;
import com.lesofn.archforge.server.admin.dto.TotpSetupResponse;
import com.lesofn.archforge.server.admin.dto.TotpStatusResponse;
import com.lesofn.archforge.server.admin.dto.TotpRecoveryCodesResponse;
import com.lesofn.archforge.server.admin.dto.request.TotpSetupRequest;
import com.lesofn.archforge.server.admin.dto.request.TotpConfirmRequest;
import com.lesofn.archforge.server.admin.dto.request.TotpReauthenticationRequest;
import com.lesofn.archforge.server.admin.service.user.TotpService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/admin/user/totp")
@RequiredArgsConstructor
public class TotpController {
    private final TotpService service;

    @GetMapping
    @SaCheckLogin(type = StpAdminUtil.TYPE)
    public TotpStatusResponse status() {
        return service.status(StpAdminUtil.getLoginIdAsLong());
    }

    @PostMapping("/setup")
    @SaCheckLogin(type = StpAdminUtil.TYPE)
    @RateLimit(key = "totp-setup", time = 60, maxCount = 5, limitType = RateLimit.LimitType.USER)
    public TotpSetupResponse setup(@RequestBody @Valid TotpSetupRequest request) {
        return service.setup(StpAdminUtil.getLoginIdAsLong(), request.getPassword());
    }

    @PostMapping("/confirm")
    @SaCheckLogin(type = StpAdminUtil.TYPE)
    @RateLimit(key = "totp-confirm", time = 60, maxCount = 5, limitType = RateLimit.LimitType.USER)
    public TotpRecoveryCodesResponse confirm(@RequestBody @Valid TotpConfirmRequest request) {
        return service.confirm(StpAdminUtil.getLoginIdAsLong(), request.getEnrollmentId(), request.getCode());
    }

    @PostMapping("/disable")
    @SaCheckLogin(type = StpAdminUtil.TYPE)
    @RateLimit(key = "totp-disable", time = 60, maxCount = 5, limitType = RateLimit.LimitType.USER)
    public Boolean disable(@RequestBody @Valid TotpReauthenticationRequest request) {
        service.disable(StpAdminUtil.getLoginIdAsLong(), request.getPassword(), request.getCode(), request.getRecoveryCode());
        return true;
    }

    @PostMapping("/recovery-codes")
    @SaCheckLogin(type = StpAdminUtil.TYPE)
    @RateLimit(key = "totp-recovery", time = 60, maxCount = 5, limitType = RateLimit.LimitType.USER)
    public TotpRecoveryCodesResponse rotateRecoveryCodes(@RequestBody @Valid TotpReauthenticationRequest request) {
        return service.rotateRecoveryCodes(StpAdminUtil.getLoginIdAsLong(), request.getPassword(), request.getCode(),
                request.getRecoveryCode());
    }
}
