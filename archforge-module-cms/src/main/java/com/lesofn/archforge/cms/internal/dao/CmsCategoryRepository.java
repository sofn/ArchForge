package com.lesofn.archforge.cms.internal.dao;

import com.lesofn.archforge.cms.api.domain.CmsCategory;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

@Repository
public interface CmsCategoryRepository extends JpaRepository<CmsCategory, Long>, JpaSpecificationExecutor<CmsCategory> {

    Optional<CmsCategory> findByIdAndDeletedFalse(Long id);

    List<CmsCategory> findByIdInAndDeletedFalse(java.util.Collection<Long> ids);

    Optional<CmsCategory> findBySlugAndDeletedFalse(String slug);

    boolean existsBySlugAndDeletedFalse(String slug);

    List<CmsCategory> findTop200ByStatusAndDeletedFalseOrderBySortOrderAsc(Integer status);
}
