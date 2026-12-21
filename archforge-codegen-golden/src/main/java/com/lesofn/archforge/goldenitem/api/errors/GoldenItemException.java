package com.lesofn.archforge.goldenitem.api.errors;

import com.lesofn.archforge.common.error.api.ErrorCode;
import com.lesofn.archforge.common.error.api.ProjectModule;
import com.lesofn.archforge.common.error.exception.BaseRuntimeException;
import com.lesofn.archforge.common.error.manager.ErrorInfo;

public class GoldenItemException extends BaseRuntimeException {

    public GoldenItemException(String message) {
        super(message);
    }

    public GoldenItemException(String message, Throwable cause) {
        super(message, cause);
    }

    public GoldenItemException(Throwable cause) {
        super(cause);
    }

    public GoldenItemException(ErrorInfo errorInfo) {
        super(errorInfo);
    }

    public GoldenItemException(ErrorCode errorCode) {
        super(errorCode);
    }

    public GoldenItemException(ErrorCode errorCode, Object... args) {
        super(errorCode, args);
    }

    @Override
    public ProjectModule projectModule() {
        return GoldenItemProjectModule.INSTANCE;
    }
}
