package com.lesofn.archforge.cms.api.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

@Getter
@RequiredArgsConstructor
public enum CmsArticleStatus {
    DRAFT(0, "草稿"),
    PUBLISHED(1, "已发布"),
    OFFLINE(2, "已下线"),
    REJECTED(3, "已退回");

    private final int code;
    private final String label;

    public boolean isPublished() { return this == PUBLISHED; }

    public static @Nullable CmsArticleStatus fromCode(@Nullable Integer code) {
        if (code == null) {
            return null;
        }
        for (CmsArticleStatus status : values()) {
            if (status.code == code) {
                return status;
            }
        }
        return null;
    }
}
