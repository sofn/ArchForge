package com.lesofn.archforge.cms.api.service;

import com.lesofn.archforge.cms.api.domain.CmsArticle;
import org.jspecify.annotations.Nullable;
import com.lesofn.archforge.cms.api.enums.CmsArticleStatus;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public interface CmsArticleService {

    /**
     * Published articles by slug, as the C-end reads them. Every write that can change what a slug shows evicts
     * the whole cache on all nodes; a miss is not cached, so creating an article needs no eviction.
     */
    String PUBLISHED_ARTICLE_CACHE = "cms:article:published";

    Page<CmsArticle> pagePublished(Pageable pageable, @Nullable Long categoryId, @Nullable String keyword);

    Page<CmsArticle> pageAll(Pageable pageable, @Nullable Long categoryId, @Nullable String keyword,
            @Nullable CmsArticleStatus status);

    Page<CmsArticle> pageByAuthorId(Pageable pageable, Long authorId);

    Optional<CmsArticle> findPublishedBySlug(String slug);

    Optional<CmsArticle> findBySlug(String slug);

    Optional<CmsArticle> findById(Long id);

    CmsArticle create(CmsArticle article);

    /**
     * Applies the changes when {@code expectedVersion} is still the stored version; otherwise somebody else saved first
     * and the call fails with ARTICLE_VERSION_CONFLICT. A rejected article goes back to draft.
     */
    CmsArticle update(CmsArticle article, long expectedVersion);

    /**
     * {@link #update} for the author's own article. Not found unless {@code authorId} wrote it; refused once it has been
     * published. The slug is kept.
     */
    CmsArticle reviseByAuthor(Long authorId, CmsArticle article, long expectedVersion);

    /** Soft-deletes the author's own article, under the same conditions as {@link #reviseByAuthor}. */
    void deleteByAuthor(Long authorId, Long id);

    void delete(Long id);

    CmsArticle publish(Long id, long expectedVersion);

    CmsArticle offline(Long id);

    /** Sends a draft back to its author. */
    CmsArticle reject(Long id, String reason);

    /** Sets, or with null clears, the time a draft publishes itself. */
    CmsArticle schedule(Long id, @Nullable LocalDateTime publishAt);

    /** Publishes every draft whose scheduled time is not after {@code now}; returns how many. */
    int publishDue(LocalDateTime now);

    /** Non-deleted articles in this status. */
    long countByStatus(CmsArticleStatus status);

    /** Non-deleted articles created before {@code instant}. */
    long countCreatedBefore(LocalDateTime instant);

    /** Articles that are not soft-deleted. */
    long countNotDeleted();

    /** Published article count per category id, in one query. */
    Map<Long, Long> countPublishedByCategory();

    /** Total non-deleted article count per category id, in one query. */
    Map<Long, Long> countAllByCategory();

    /** The {@code limit} most recently created articles (highest id first). */
    List<CmsArticle> latest(int limit);
}
