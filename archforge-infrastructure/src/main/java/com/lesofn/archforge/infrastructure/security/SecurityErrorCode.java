package com.lesofn.archforge.infrastructure.security;

import com.lesofn.archforge.common.error.ArchForgeProjectModule;
import com.lesofn.archforge.common.error.api.ErrorCode;
import com.lesofn.archforge.common.error.manager.ErrorManager;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 安全模块错误码（幂等、数据权限）。
 *
 * <p>
 * 注册到 {@link ArchForgeProjectModule#ADMIN_AUTH}，nodeNum 从 44 起跳，避免与
 * {@link com.lesofn.archforge.infrastructure.auth.errors.AdminAuthErrorCode} 冲突。
 */
@Getter
@AllArgsConstructor
public enum SecurityErrorCode implements ErrorCode {

    IDEMPOTENT_TOKEN_MISSING(44, "Missing idempotent token"),
    IDEMPOTENT_TOKEN_INVALID(45, "Invalid or expired idempotent token"),
    IDEMPOTENT_REJECT(46, "Duplicate request rejected"),
    DATA_SCOPE_DENIED(47, "Data scope denied");

    private final int nodeNum;
    private final String msg;

    static {
        for (SecurityErrorCode code : values()) {
            ErrorManager.register(ArchForgeProjectModule.ADMIN_AUTH, code);
        }
    }
}
