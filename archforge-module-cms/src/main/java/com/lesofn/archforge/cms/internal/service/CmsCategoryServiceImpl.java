package com.lesofn.archforge.cms.internal.service;

import com.lesofn.archforge.cms.api.domain.CmsCategory;
import com.lesofn.archforge.cms.api.errors.CmsErrorCode;
import com.lesofn.archforge.cms.api.errors.CmsException;
import com.lesofn.archforge.cms.api.service.CmsArticleService;
import com.lesofn.archforge.cms.api.service.CmsCategoryService;
import com.lesofn.archforge.cms.internal.dao.CmsArticleRepository;
import com.lesofn.archforge.cms.internal.dao.CmsCategoryRepository;
import jakarta.persistence.criteria.Predicate;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class CmsCategoryServiceImpl implements CmsCategoryService {

    private static final char LIKE_ESCAPE_CHAR = '\\';

    private final CmsCategoryRepository categoryRepository;
    private final CmsArticleRepository articleRepository;

    @Override
    public List<CmsCategory> listVisible() {
        return categoryRepository.findTop200ByStatusAndDeletedFalseOrderBySortOrderAsc(1);
    }

    @Override
    public Page<CmsCategory> page(Pageable pageable, @Nullable String name) {
        Specification<CmsCategory> spec = (root, query, cb) -> {
            Predicate predicate = cb.equal(root.get("deleted"), false);
            if (StringUtils.hasText(name)) {
                String pattern = "%" + CmsArticleServiceImpl.escapeLike(name.toLowerCase(Locale.ROOT)) + "%";
                predicate = cb.and(predicate, cb.like(cb.lower(root.get("name")), pattern, LIKE_ESCAPE_CHAR));
            }
            return predicate;
        };
        return categoryRepository.findAll(spec, pageable);
    }

    @Override
    public Optional<CmsCategory> findById(Long id) {
        return categoryRepository.findByIdAndDeletedFalse(id);
    }

    @Override
    public Map<Long, CmsCategory> findAllByIds(Collection<Long> ids) {
        if (ids.isEmpty()) {
            return Collections.emptyMap();
        }
        return categoryRepository.findByIdInAndDeletedFalse(ids).stream()
                .collect(Collectors.toMap(CmsCategory::getId, Function.identity(), (a, b) -> a));
    }

    @Override
    public Optional<CmsCategory> findBySlug(String slug) {
        return categoryRepository.findBySlugAndDeletedFalse(slug);
    }

    @Override
    @Transactional
    public CmsCategory create(CmsCategory category) {
        if (categoryRepository.existsBySlugAndDeletedFalse(category.getSlug())) {
            throw new CmsException(CmsErrorCode.SLUG_EXISTS);
        }
        try {
            return categoryRepository.saveAndFlush(category);
        } catch (DataIntegrityViolationException e) {
            throw new CmsException(CmsErrorCode.SLUG_EXISTS);
        }
    }

    @Override
    @Transactional
    // an article is readable only while its category is visible
    @CacheEvict(cacheNames = CmsArticleService.PUBLISHED_ARTICLE_CACHE, allEntries = true)
    public CmsCategory update(CmsCategory category) {
        CmsCategory existing = categoryRepository.findByIdAndDeletedFalse(category.getId())
                .orElseThrow(() -> new CmsException(CmsErrorCode.CATEGORY_NOT_FOUND));
        categoryRepository.findBySlugAndDeletedFalse(category.getSlug())
                .filter(c -> !c.getId().equals(category.getId()))
                .ifPresent(c -> {
                    throw new CmsException(CmsErrorCode.SLUG_EXISTS);
                });
        existing.setName(category.getName())
                .setSlug(category.getSlug())
                .setSortOrder(category.getSortOrder())
                .setStatus(category.getStatus());
        if (category.getUpdaterId() != null) {
            existing.setUpdaterId(category.getUpdaterId());
        }
        try {
            return categoryRepository.saveAndFlush(existing);
        } catch (DataIntegrityViolationException e) {
            throw new CmsException(CmsErrorCode.SLUG_EXISTS);
        }
    }

    @Override
    @Transactional
    // an article is readable only while its category is visible
    @CacheEvict(cacheNames = CmsArticleService.PUBLISHED_ARTICLE_CACHE, allEntries = true)
    public void delete(Long id) {
        CmsCategory category = categoryRepository.findByIdAndDeletedFalse(id)
                .orElseThrow(() -> new CmsException(CmsErrorCode.CATEGORY_NOT_FOUND));
        long count = articleRepository.countByCategoryIdAndDeletedFalse(id);
        if (count > 0) {
            throw new CmsException(CmsErrorCode.CATEGORY_HAS_ARTICLES);
        }
        category.setDeleted(true);
        categoryRepository.save(category);
    }
}
