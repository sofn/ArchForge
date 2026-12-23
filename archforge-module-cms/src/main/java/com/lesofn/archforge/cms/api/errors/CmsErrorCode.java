package com.lesofn.archforge.cms.api.errors;

import com.lesofn.archforge.common.error.api.ErrorCode;
import com.lesofn.archforge.common.error.manager.ErrorManager;
import com.lesofn.archforge.common.error.ArchForgeProjectModule;
import lombok.Getter;

@Getter
public enum CmsErrorCode implements ErrorCode {
    CATEGORY_NOT_FOUND(1, "分类不存在"),
    ARTICLE_NOT_FOUND(2, "文章不存在"),
    SLUG_EXISTS(3, "URL标识已存在"),
    CATEGORY_HAS_ARTICLES(4, "分类下存在文章，无法删除"),
    STATUS_TRANSITION_INVALID(5, "文章状态转换非法"),
    ARTICLE_VERSION_CONFLICT(6, "文章已被其他人修改，请刷新后重试"),
    ARTICLE_NOT_EDITABLE(7, "只有草稿或被退回的文章可以由作者修改或删除");

    private final int nodeNum;
    private final String msg;

    CmsErrorCode(int nodeNum, String msg) {
        this.nodeNum = nodeNum;
        this.msg = msg;
        ErrorManager.register(ArchForgeProjectModule.CMS, this);
    }
}
