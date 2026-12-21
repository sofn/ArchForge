package com.lesofn.archforge.goldenitem.api.errors;

import com.lesofn.archforge.common.error.api.ErrorCode;
import com.lesofn.archforge.common.error.manager.ErrorManager;
import lombok.Getter;

@Getter
public enum GoldenItemErrorCode implements ErrorCode {
    GOLDENITEM_NOT_EXISTS(1, "Golden item不存在"),
    GOLDENITEM_DUPLICATE(2, "Golden item已存在"),
    GOLDENITEM_INVALID_STATUS(3, "Golden item状态非法");

    private final int nodeNum;
    private final String msg;

    GoldenItemErrorCode(int nodeNum, String msg) {
        this.nodeNum = nodeNum;
        this.msg = msg;
        ErrorManager.register(GoldenItemProjectModule.INSTANCE, this);
    }
}
