package com.lesofn.archforge.goldenitem.internal.service;

import com.lesofn.archforge.goldenitem.api.dto.GoldenItemCreateRequest;
import com.lesofn.archforge.goldenitem.api.dto.GoldenItemListRequest;
import com.lesofn.archforge.goldenitem.api.dto.GoldenItemPageResult;
import com.lesofn.archforge.goldenitem.api.dto.GoldenItemResponse;
import com.lesofn.archforge.goldenitem.api.dto.GoldenItemUpdateRequest;
import com.lesofn.archforge.goldenitem.api.domain.GoldenItem;
import com.lesofn.archforge.goldenitem.api.errors.GoldenItemErrorCode;
import com.lesofn.archforge.goldenitem.api.errors.GoldenItemException;
import com.lesofn.archforge.goldenitem.internal.dao.GoldenItemRepository;
import jakarta.persistence.criteria.Predicate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
public class GoldenItemService {

    private final GoldenItemRepository goldenItemRepository;

    public Optional<GoldenItem> getById(Long id) {
        return goldenItemRepository.findById(id)
                .filter(it -> !Boolean.TRUE.equals(it.getDeleted()));
    }

    public GoldenItem findById(Long id) {
        return getById(id).orElseThrow(() -> new GoldenItemException(GoldenItemErrorCode.GOLDENITEM_NOT_EXISTS));
    }

    public GoldenItemResponse detail(Long id) {
        return toResponse(findById(id));
    }

    @Transactional
    public Long create(GoldenItemCreateRequest request) {
        GoldenItem entity = GoldenItem.create(request);
        GoldenItem saved = goldenItemRepository.save(entity);
        return saved.getId();
    }

    @Transactional
    public Boolean update(GoldenItemUpdateRequest request) {
        GoldenItem entity = findById(request.getId());
        entity.updateFrom(request);
        goldenItemRepository.save(entity);
        return true;
    }

    @Transactional
    public Boolean delete(Long id) {
        GoldenItem entity = findById(id);
        entity.softDelete();
        goldenItemRepository.save(entity);
        return true;
    }

    public GoldenItemPageResult<GoldenItemResponse> list(GoldenItemListRequest request) {
        int currentPage = request.getCurrentPage() != null && request.getCurrentPage() > 0
                ? request.getCurrentPage()
                : 1;
        int pageSize = request.getPageSize() != null && request.getPageSize() > 0
                ? Math.min(request.getPageSize(), 100)
                : 10;
        Pageable pageable = PageRequest.of(currentPage - 1, pageSize);

        Specification<GoldenItem> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("deleted"), false));
            if (StringUtils.hasText(request.getName())) {
                predicates.add(cb.like(root.get("name"), "%" + escapeLike(request.getName()) + "%", '!'));
            }
            if (StringUtils.hasText(request.getSummary())) {
                predicates.add(cb.like(root.get("summary"), "%" + escapeLike(request.getSummary()) + "%", '!'));
            }
            if (request.getQuantity() != null) {
                predicates.add(cb.equal(root.get("quantity"), request.getQuantity()));
            }
            if (request.getActive() != null) {
                predicates.add(cb.equal(root.get("active"), request.getActive()));
            }
            if (request.getDueDate() != null) {
                predicates.add(cb.equal(root.get("dueDate"), request.getDueDate()));
            }
            if (StringUtils.hasText(request.getState())) {
                predicates.add(cb.like(root.get("state"), "%" + escapeLike(request.getState()) + "%", '!'));
            }
            if (request.getExternalId() != null) {
                predicates.add(cb.equal(root.get("externalId"), request.getExternalId()));
            }
            if (StringUtils.hasText(request.getKeyword())) {
                List<Predicate> keywordPredicates = new ArrayList<>();
                keywordPredicates.add(cb.like(root.get("name"), "%" + escapeLike(request.getKeyword()) + "%", '!'));
                keywordPredicates.add(cb.like(root.get("summary"), "%" + escapeLike(request.getKeyword()) + "%", '!'));
                keywordPredicates.add(cb.like(root.get("state"), "%" + escapeLike(request.getKeyword()) + "%", '!'));
                predicates.add(cb.or(keywordPredicates.toArray(new Predicate[0])));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<GoldenItem> page = goldenItemRepository.findAll(spec, pageable);
        List<GoldenItemResponse> list = page.getContent().stream()
                .map(this::toResponse)
                .toList();
        return GoldenItemPageResult.of(list, page.getTotalElements(), pageSize, currentPage);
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

    private static String escapeLike(@Nullable String value) {
        if (value == null) {
            return "";
        }
        return value.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }
}
