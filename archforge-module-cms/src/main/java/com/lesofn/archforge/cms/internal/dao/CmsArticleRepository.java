package com.lesofn.archforge.cms.internal.dao;

import com.lesofn.archforge.cms.api.domain.CmsArticle;
import com.lesofn.archforge.cms.api.enums.CmsArticleStatus;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

@Repository
public interface CmsArticleRepository extends JpaRepository<CmsArticle, Long>, JpaSpecificationExecutor<CmsArticle> {

    Optional<CmsArticle> findByIdAndDeletedFalse(Long id);

    Optional<CmsArticle> findBySlugAndStatusAndDeletedFalse(String slug, CmsArticleStatus status);

    Optional<CmsArticle> findBySlugAndDeletedFalse(String slug);

    long countByCategoryIdAndDeletedFalse(Long categoryId);

    long countByCategoryIdAndStatusAndDeletedFalse(Long categoryId, CmsArticleStatus status);

    long countByDeletedFalse();

    long countByStatusAndDeletedFalse(CmsArticleStatus status);

    long countByDeletedFalseAndCreateTimeLessThan(LocalDateTime instant);

    List<CmsArticle> findByStatusAndScheduledPublishTimeLessThanEqualAndDeletedFalse(CmsArticleStatus status,
            LocalDateTime instant);

    Page<CmsArticle> findByDeletedFalse(Pageable pageable);

    /** Rows of (categoryId, count) for the given status. */
    @Query("select a.categoryId, count(a) from CmsArticle a where a.status = :status and a.deleted = false " +
            "group by a.categoryId")
    List<Object[]> countByCategory(@Param("status") CmsArticleStatus status);

    /** Rows of (categoryId, count) for all non-deleted articles regardless of status. */
    @Query("select a.categoryId, count(a) from CmsArticle a where a.deleted = false group by a.categoryId")
    List<Object[]> countAllByCategory();

    Page<CmsArticle> findByStatusAndDeletedFalse(CmsArticleStatus status, Pageable pageable);

    Page<CmsArticle> findByCategoryIdAndStatusAndDeletedFalse(
            Long categoryId, CmsArticleStatus status, Pageable pageable);
}
