package com.lesofn.archforge.cms.api.domain;

import com.lesofn.archforge.cms.api.enums.CmsArticleStatus;
import com.lesofn.archforge.cms.api.errors.CmsErrorCode;
import com.lesofn.archforge.cms.api.errors.CmsException;
import com.lesofn.archforge.common.repository.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.LocalDateTime;
import java.time.ZoneId;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.Accessors;
import org.hibernate.annotations.DynamicInsert;
import org.hibernate.annotations.DynamicUpdate;
import org.jspecify.annotations.Nullable;

@Setter
@Getter
@Accessors(chain = true)
@Entity
@Table(name = "cms_article")
@DynamicInsert
@DynamicUpdate
public class CmsArticle extends BaseEntity<CmsArticle> {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "category_id", nullable = false)
    private Long categoryId;

    @Column(nullable = false, length = 256)
    private @Nullable String title;

    @Column(nullable = false, length = 256)
    private String slug;

    @Column(length = 1024)
    private @Nullable String summary;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(name = "cover_image_file_id")
    private @Nullable Long coverImageFileId;

    /** C 端作者/管理员用户 ID */
    @Column(name = "author_id")
    private @Nullable Long authorId;

    @Setter(AccessLevel.NONE)
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private CmsArticleStatus status = CmsArticleStatus.DRAFT;

    @Setter(AccessLevel.NONE)
    @Column(name = "publish_time")
    private @Nullable LocalDateTime publishTime;

    /** Why a reviewer sent the article back; only set while the status is REJECTED. */
    @Setter(AccessLevel.NONE)
    @Column(name = "reject_reason", length = 500)
    private @Nullable String rejectReason;

    /** When a draft goes live on its own; cleared once it is published or rejected. */
    @Setter(AccessLevel.NONE)
    @Column(name = "scheduled_publish_time")
    private @Nullable LocalDateTime scheduledPublishTime;

    @Setter(AccessLevel.NONE)
    @Version
    @Column(nullable = false)
    private Long version = 0L;

    public CmsArticle publish() {
        if (this.status != CmsArticleStatus.DRAFT && this.status != CmsArticleStatus.OFFLINE) {
            throw new CmsException(CmsErrorCode.STATUS_TRANSITION_INVALID);
        }
        this.status = CmsArticleStatus.PUBLISHED;
        this.publishTime = LocalDateTime.now(ZoneId.systemDefault());
        this.scheduledPublishTime = null;
        return this;
    }

    public CmsArticle offline() {
        if (this.status != CmsArticleStatus.PUBLISHED) {
            throw new CmsException(CmsErrorCode.STATUS_TRANSITION_INVALID);
        }
        this.status = CmsArticleStatus.OFFLINE;
        return this;
    }

    /** A reviewer sends a draft back to its author with a reason. */
    public CmsArticle reject(String reason) {
        requireDraft();
        this.status = CmsArticleStatus.REJECTED;
        this.rejectReason = reason;
        this.scheduledPublishTime = null;
        return this;
    }

    /** The draft publishes itself at {@code publishAt}; null cancels the schedule. */
    public CmsArticle schedule(@Nullable LocalDateTime publishAt) {
        requireDraft();
        this.scheduledPublishTime = publishAt;
        return this;
    }

    /** An edited article that had been rejected goes back to review as a draft. */
    public CmsArticle resubmit() {
        if (this.status == CmsArticleStatus.REJECTED) {
            this.status = CmsArticleStatus.DRAFT;
            this.rejectReason = null;
        }
        return this;
    }

    /** Authors may change or delete their article only before it has been published. */
    public boolean isEditableByAuthor() {
        return this.status == CmsArticleStatus.DRAFT || this.status == CmsArticleStatus.REJECTED;
    }

    private void requireDraft() {
        if (this.status != CmsArticleStatus.DRAFT) {
            throw new CmsException(CmsErrorCode.STATUS_TRANSITION_INVALID);
        }
    }
}
