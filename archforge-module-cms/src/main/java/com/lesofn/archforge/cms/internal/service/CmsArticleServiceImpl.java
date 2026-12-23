package com.lesofn.archforge.cms.internal.service;

import com.lesofn.archforge.cms.api.domain.CmsArticle;
import com.lesofn.archforge.cms.api.domain.CmsCategory;
import com.lesofn.archforge.cms.api.enums.CmsArticleStatus;
import com.lesofn.archforge.cms.api.errors.CmsErrorCode;
import com.lesofn.archforge.cms.api.errors.CmsException;
import com.lesofn.archforge.cms.api.service.CmsArticleService;
import com.lesofn.archforge.cms.internal.dao.CmsArticleRepository;
import com.lesofn.archforge.cms.internal.dao.CmsCategoryRepository;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class CmsArticleServiceImpl implements CmsArticleService {

    private static final char LIKE_ESCAPE_CHAR = '\\';

    private final CmsArticleRepository articleRepository;
    private final CmsCategoryRepository categoryRepository;

    private Specification<CmsArticle> buildSpec(@Nullable Long categoryId, @Nullable String keyword,
            @Nullable CmsArticleStatus status, boolean visibleCategoryOnly) {
        return (root, query, cb) -> {
            Predicate predicate = cb.equal(root.get("deleted"), false);
            if (categoryId != null) {
                predicate = cb.and(predicate, cb.equal(root.get("categoryId"), categoryId));
            }
            if (StringUtils.hasText(keyword)) {
                String pattern = "%" + escapeLike(keyword.toLowerCase(Locale.ROOT)) + "%";
                predicate = cb.and(predicate,
                        cb.or(
                                cb.like(cb.lower(root.get("title")), pattern, LIKE_ESCAPE_CHAR),
                                cb.like(cb.lower(root.get("summary")), pattern, LIKE_ESCAPE_CHAR)));
            }
            if (status != null) {
                predicate = cb.and(predicate, cb.equal(root.get("status"), status));
            }
            if (visibleCategoryOnly && query != null) {
                Subquery<Long> visibleCat = query.subquery(Long.class);
                Root<CmsCategory> catRoot = visibleCat.from(CmsCategory.class);
                visibleCat.select(catRoot.get("id")).where(
                        cb.equal(catRoot.get("id"), root.get("categoryId")),
                        cb.equal(catRoot.get("deleted"), false),
                        cb.equal(catRoot.get("status"), 1));
                predicate = cb.and(predicate, cb.exists(visibleCat));
            }
            return predicate;
        };
    }

    @Override
    public Page<CmsArticle> pagePublished(Pageable pageable, @Nullable Long categoryId, @Nullable String keyword) {
        return articleRepository.findAll(buildSpec(categoryId, keyword, CmsArticleStatus.PUBLISHED, true), pageable);
    }

    @Override
    public Page<CmsArticle> pageAll(Pageable pageable, @Nullable Long categoryId, @Nullable String keyword,
            @Nullable CmsArticleStatus status) {
        return articleRepository.findAll(buildSpec(categoryId, keyword, status, false), pageable);
    }

    @Override
    public Page<CmsArticle> pageByAuthorId(Pageable pageable, Long authorId) {
        return articleRepository.findAll(
                (root, query, cb) -> cb.and(
                        cb.equal(root.get("deleted"), false),
                        cb.equal(root.get("authorId"), authorId)),
                pageable);
    }

    @Override
    public Map<Long, Long> countPublishedByCategory() {
        return articleRepository.countByCategory(CmsArticleStatus.PUBLISHED).stream()
                .collect(Collectors.toMap(row -> (Long) row[0], row -> (Long) row[1]));
    }

    @Override
    public Map<Long, Long> countAllByCategory() {
        return articleRepository.countAllByCategory().stream()
                .collect(Collectors.toMap(row -> (Long) row[0], row -> (Long) row[1]));
    }

    @Override
    @Cacheable(cacheNames = PUBLISHED_ARTICLE_CACHE, key = "#slug", unless = "#result == null")
    public Optional<CmsArticle> findPublishedBySlug(String slug) {
        return articleRepository.findBySlugAndStatusAndDeletedFalse(slug, CmsArticleStatus.PUBLISHED)
                .filter(article -> categoryRepository.findByIdAndDeletedFalse(article.getCategoryId())
                        .map(CmsCategory::isVisible)
                        .orElse(false));
    }

    @Override
    public Optional<CmsArticle> findBySlug(String slug) {
        return articleRepository.findBySlugAndDeletedFalse(slug);
    }

    @Override
    public Optional<CmsArticle> findById(Long id) {
        return articleRepository.findByIdAndDeletedFalse(id);
    }

    @Override
    @Transactional
    public CmsArticle create(CmsArticle article) {
        validateCategory(article.getCategoryId());
        if (articleRepository.findBySlugAndDeletedFalse(article.getSlug()).isPresent()) {
            throw new CmsException(CmsErrorCode.SLUG_EXISTS);
        }
        String sanitizedContent = CmsContentSanitizer.sanitize(article.getContent());
        if (sanitizedContent != null) {
            article.setContent(sanitizedContent);
        }
        try {
            return articleRepository.saveAndFlush(article);
        } catch (DataIntegrityViolationException e) {
            throw new CmsException(CmsErrorCode.SLUG_EXISTS);
        }
    }

    @Override
    @Transactional
    // shortcut: evicts every entry, switch to per-slug eviction when the article count makes that matter
    @CacheEvict(cacheNames = PUBLISHED_ARTICLE_CACHE, allEntries = true)
    public CmsArticle update(CmsArticle article, long expectedVersion) {
        CmsArticle existing = articleRepository.findByIdAndDeletedFalse(article.getId())
                .orElseThrow(() -> new CmsException(CmsErrorCode.ARTICLE_NOT_FOUND));
        return applyUpdate(existing, article, expectedVersion);
    }

    @Override
    @Transactional
    @CacheEvict(cacheNames = PUBLISHED_ARTICLE_CACHE, allEntries = true)
    public CmsArticle reviseByAuthor(Long authorId, CmsArticle article, long expectedVersion) {
        CmsArticle existing = editableBy(authorId, article.getId());
        article.setSlug(existing.getSlug());
        return applyUpdate(existing, article, expectedVersion);
    }

    @Override
    @Transactional
    @CacheEvict(cacheNames = PUBLISHED_ARTICLE_CACHE, allEntries = true)
    public void deleteByAuthor(Long authorId, Long id) {
        CmsArticle article = editableBy(authorId, id);
        article.setDeleted(true);
        articleRepository.save(article);
    }

    private CmsArticle applyUpdate(CmsArticle existing, CmsArticle article, long expectedVersion) {
        if (existing.getVersion() != expectedVersion) {
            throw new CmsException(CmsErrorCode.ARTICLE_VERSION_CONFLICT);
        }
        validateCategory(article.getCategoryId());
        checkSlugUnique(article.getSlug(), existing.getId());
        String sanitizedContent = CmsContentSanitizer.sanitize(article.getContent());
        existing.setCategoryId(article.getCategoryId())
                .setTitle(article.getTitle())
                .setSlug(article.getSlug())
                .setSummary(article.getSummary())
                .setContent(sanitizedContent != null ? sanitizedContent : "")
                .setCoverImageFileId(article.getCoverImageFileId())
                .resubmit();
        if (article.getUpdaterId() != null) {
            existing.setUpdaterId(article.getUpdaterId());
        }
        try {
            return articleRepository.saveAndFlush(existing);
        } catch (OptimisticLockingFailureException e) {
            throw new CmsException(CmsErrorCode.ARTICLE_VERSION_CONFLICT);
        } catch (DataIntegrityViolationException e) {
            throw new CmsException(CmsErrorCode.SLUG_EXISTS);
        }
    }

    /** The article when {@code authorId} wrote it and it has not been published yet. Someone else's reads as missing. */
    private CmsArticle editableBy(Long authorId, Long id) {
        CmsArticle article = articleRepository.findByIdAndDeletedFalse(id)
                .filter(found -> authorId.equals(found.getAuthorId()))
                .orElseThrow(() -> new CmsException(CmsErrorCode.ARTICLE_NOT_FOUND));
        if (!article.isEditableByAuthor()) {
            throw new CmsException(CmsErrorCode.ARTICLE_NOT_EDITABLE);
        }
        return article;
    }

    @Override
    @Transactional
    @CacheEvict(cacheNames = PUBLISHED_ARTICLE_CACHE, allEntries = true)
    public void delete(Long id) {
        CmsArticle article = articleRepository.findByIdAndDeletedFalse(id)
                .orElseThrow(() -> new CmsException(CmsErrorCode.ARTICLE_NOT_FOUND));
        article.setDeleted(true);
        articleRepository.save(article);
    }

    @Override
    @Transactional
    @CacheEvict(cacheNames = PUBLISHED_ARTICLE_CACHE, allEntries = true)
    public CmsArticle publish(Long id) {
        CmsArticle article = articleRepository.findByIdAndDeletedFalse(id)
                .orElseThrow(() -> new CmsException(CmsErrorCode.ARTICLE_NOT_FOUND));
        return articleRepository.save(article.publish());
    }

    @Override
    @Transactional
    @CacheEvict(cacheNames = PUBLISHED_ARTICLE_CACHE, allEntries = true)
    public CmsArticle offline(Long id) {
        CmsArticle article = articleRepository.findByIdAndDeletedFalse(id)
                .orElseThrow(() -> new CmsException(CmsErrorCode.ARTICLE_NOT_FOUND));
        return articleRepository.save(article.offline());
    }

    @Override
    @Transactional
    @CacheEvict(cacheNames = PUBLISHED_ARTICLE_CACHE, allEntries = true)
    public CmsArticle reject(Long id, String reason) {
        CmsArticle article = articleRepository.findByIdAndDeletedFalse(id)
                .orElseThrow(() -> new CmsException(CmsErrorCode.ARTICLE_NOT_FOUND));
        return articleRepository.save(article.reject(reason));
    }

    @Override
    @Transactional
    @CacheEvict(cacheNames = PUBLISHED_ARTICLE_CACHE, allEntries = true)
    public CmsArticle schedule(Long id, @Nullable LocalDateTime publishAt) {
        CmsArticle article = articleRepository.findByIdAndDeletedFalse(id)
                .orElseThrow(() -> new CmsException(CmsErrorCode.ARTICLE_NOT_FOUND));
        return articleRepository.save(article.schedule(publishAt));
    }

    @Override
    @Transactional
    @CacheEvict(cacheNames = PUBLISHED_ARTICLE_CACHE, allEntries = true)
    public int publishDue(LocalDateTime now) {
        List<CmsArticle> due = articleRepository.findByStatusAndScheduledPublishTimeLessThanEqualAndDeletedFalse(
                CmsArticleStatus.DRAFT, now);
        due.forEach(CmsArticle::publish);
        articleRepository.saveAll(due);
        return due.size();
    }

    @Override
    public long countByStatus(CmsArticleStatus status) {
        return articleRepository.countByStatusAndDeletedFalse(status);
    }

    @Override
    public long countCreatedBefore(LocalDateTime instant) {
        return articleRepository.countByDeletedFalseAndCreateTimeLessThan(instant);
    }

    private void validateCategory(Long categoryId) {
        if (categoryRepository.findByIdAndDeletedFalse(categoryId).isEmpty()) {
            throw new CmsException(CmsErrorCode.CATEGORY_NOT_FOUND);
        }
    }

    private void checkSlugUnique(String slug, Long excludeId) {
        articleRepository.findBySlugAndDeletedFalse(slug)
                .filter(a -> !a.getId().equals(excludeId))
                .ifPresent(a -> {
                    throw new CmsException(CmsErrorCode.SLUG_EXISTS);
                });
    }

    @Override
    public long countNotDeleted() {
        return articleRepository.countByDeletedFalse();
    }

    @Override
    public List<CmsArticle> latest(int limit) {
        int safeLimit = Math.clamp(limit, 1, 100);
        return articleRepository
                .findByDeletedFalse(PageRequest.of(0, safeLimit, Sort.by(Sort.Direction.DESC, "id")))
                .getContent();
    }

    static String escapeLike(String raw) {
        return raw.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
