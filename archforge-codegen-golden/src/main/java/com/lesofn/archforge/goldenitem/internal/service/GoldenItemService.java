package com.lesofn.archforge.goldenitem.internal.service;

import com.lesofn.archforge.goldenitem.api.dto.GoldenItemCreateRequest;
import com.lesofn.archforge.goldenitem.api.dto.GoldenItemListRequest;
import com.lesofn.archforge.common.api.dto.PageResponse;
import com.lesofn.archforge.goldenitem.api.dto.GoldenItemResponse;
import com.lesofn.archforge.goldenitem.api.dto.GoldenItemUpdateRequest;
import com.lesofn.archforge.goldenitem.api.domain.GoldenItem;
import com.lesofn.archforge.goldenitem.api.errors.GoldenItemErrorCode;
import com.lesofn.archforge.goldenitem.api.errors.GoldenItemException;
import com.lesofn.archforge.goldenitem.internal.dao.GoldenItemRepository;
import com.lesofn.archforge.goldenitem.internal.dao.GoldenItemQuery;
import com.lesofn.archforge.common.utils.query.QueryHelp;
import com.lesofn.archforge.common.auth.DataScopeEnum;
import com.lesofn.archforge.infrastructure.auth.LoginContext;
import com.lesofn.archforge.infrastructure.security.datascope.DataPermission;
import com.lesofn.archforge.infrastructure.security.datascope.DataScopeContext;
import com.lesofn.archforge.infrastructure.security.datascope.DataScopeContextHolder;
import com.lesofn.archforge.infrastructure.security.datascope.DataScopeSpecification;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class GoldenItemService {

    private final GoldenItemRepository goldenItemRepository;
    private final DataScopeSpecification dataScopeSpecification;

    @DataPermission(userAlias = "creatorId", deptAlias = "creatorId")
    public Optional<GoldenItem> getById(Long id) {
        Specification<GoldenItem> byId = (root, query, cb) -> cb.and(cb.equal(root.get("id"), id),
                cb.isFalse(root.get("deleted")));
        return goldenItemRepository.findOne(scoped(byId));
    }

    @DataPermission(userAlias = "creatorId", deptAlias = "creatorId")
    public GoldenItem findById(Long id) {
        return getById(id).orElseThrow(() -> new GoldenItemException(GoldenItemErrorCode.GOLDENITEM_NOT_EXISTS));
    }

    @DataPermission(userAlias = "creatorId", deptAlias = "creatorId")
    public GoldenItemResponse detail(Long id) {
        return toResponse(findById(id));
    }

    @Transactional
    @DataPermission(userAlias = "creatorId", deptAlias = "creatorId")
    public Long create(GoldenItemCreateRequest request) {
        GoldenItem entity = GoldenItem.create(request);
        LoginContext.findAdminUser().ifPresent(user -> entity.setCreatorId(user.getUserId()));
        GoldenItem saved = goldenItemRepository.saveAndFlush(entity);
        findById(saved.getId());
        return saved.getId();
    }

    @Transactional
    @DataPermission(userAlias = "creatorId", deptAlias = "creatorId")
    public Boolean update(GoldenItemUpdateRequest request) {
        GoldenItem entity = findById(request.getId());
        entity.updateFrom(request);
        goldenItemRepository.saveAndFlush(entity);
        findById(entity.getId());
        return true;
    }

    @Transactional
    @DataPermission(userAlias = "creatorId", deptAlias = "creatorId")
    public Boolean delete(Long id) {
        GoldenItem entity = findById(id);
        entity.softDelete();
        goldenItemRepository.save(entity);
        return true;
    }

    @DataPermission(userAlias = "creatorId", deptAlias = "creatorId")
    public PageResponse<GoldenItemResponse> list(GoldenItemListRequest request) {
        int currentPage = request.getCurrentPage() != null && request.getCurrentPage() > 0
                ? request.getCurrentPage()
                : 1;
        int pageSize = request.getPageSize() != null && request.getPageSize() > 0
                ? Math.min(request.getPageSize(), 100)
                : 10;
        Pageable pageable = PageRequest.of(currentPage - 1, pageSize);

        GoldenItemQuery criteria = GoldenItemQuery.from(request);
        Specification<GoldenItem> spec = (root, query, cb) -> QueryHelp.getPredicate(root, criteria, cb);

        Page<GoldenItem> page = goldenItemRepository.findAll(scoped(spec), pageable);
        List<GoldenItemResponse> list = page.getContent().stream()
                .map(this::toResponse)
                .toList();
        return PageResponse.of(list, page.getTotalElements(), pageSize, currentPage);
    }

    private GoldenItemResponse toResponse(GoldenItem entity) {
        GoldenItemResponse response = new GoldenItemResponse();
        response.setId(entity.getId());
        response.setName(entity.getName());
        response.setQuantity(entity.getQuantity());
        response.setPrice(entity.getPrice());
        response.setActive(entity.getActive());
        response.setDueDate(entity.getDueDate());
        response.setHappenedAt(entity.getHappenedAt());
        response.setState(entity.getState());
        response.setExternalId(entity.getExternalId());
        response.setSeenAt(entity.getSeenAt());
        response.setLabels(entity.getLabels());
        response.setCreateTime(entity.getCreateTime() == null ? null
                : entity.getCreateTime().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli());
        return response;
    }

    private Specification<GoldenItem> scoped(Specification<GoldenItem> spec) {
        DataScopeContext context = DataScopeContextHolder.get();
        if (context == null || context.getDataScope() == null || context.getDataScope() == DataScopeEnum.ALL) {
            return spec;
        }
        DataScopeContext mapped = DataScopeContext.builder()
                .dataScope(DataScopeEnum.ONLY_SELF)
                .userId(context.getUserId())
                .deptId(context.getDeptId())
                .customDeptIds(context.getCustomDeptIds())
                .userAlias("creatorId")
                .deptAlias("creatorId")
                .build();
        return dataScopeSpecification.apply(spec, mapped);
    }
}
