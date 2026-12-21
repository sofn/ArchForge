package ${packageBase}.internal.service;

import ${packageBase}.api.dto.${entityName}CreateRequest;
import ${packageBase}.api.dto.${entityName}ListRequest;
import ${packageBase}.api.dto.${entityName}PageResult;
import ${packageBase}.api.dto.${entityName}Response;
import ${packageBase}.api.dto.${entityName}UpdateRequest;
import ${packageBase}.api.domain.${entityName};
import ${packageBase}.api.errors.${entityName}ErrorCode;
import ${packageBase}.api.errors.${entityName}Exception;
import ${packageBase}.internal.dao.${entityName}Repository;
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
public class ${entityName}Service {

    private final ${entityName}Repository ${entityName?uncap_first}Repository;

    public Optional<${entityName}> getById(Long id) {
        return ${entityName?uncap_first}Repository.findById(id)
                .filter(it -> !Boolean.TRUE.equals(it.getDeleted()));
    }

    public ${entityName} findById(Long id) {
        return getById(id).orElseThrow(() -> new ${entityName}Exception(${entityName}ErrorCode.${entityName?upper_case}_NOT_EXISTS));
    }

    public ${entityName}Response detail(Long id) {
        return toResponse(findById(id));
    }

    @Transactional
    public Long create(${entityName}CreateRequest request) {
        ${entityName} entity = ${entityName}.create(request);
        ${entityName} saved = ${entityName?uncap_first}Repository.save(entity);
        return saved.getId();
    }

    @Transactional
    public Boolean update(${entityName}UpdateRequest request) {
        ${entityName} entity = findById(request.getId());
        entity.updateFrom(request);
        ${entityName?uncap_first}Repository.save(entity);
        return true;
    }

    @Transactional
    public Boolean delete(Long id) {
        ${entityName} entity = findById(id);
        entity.softDelete();
        ${entityName?uncap_first}Repository.save(entity);
        return true;
    }

    public ${entityName}PageResult<${entityName}Response> list(${entityName}ListRequest request) {
        int currentPage = request.getCurrentPage() != null && request.getCurrentPage() > 0
                ? request.getCurrentPage()
                : 1;
        int pageSize = request.getPageSize() != null && request.getPageSize() > 0
                ? Math.min(request.getPageSize(), 100)
                : 10;
        Pageable pageable = PageRequest.of(currentPage - 1, pageSize);

        Specification<${entityName}> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("deleted"), false));
<#list searchableColumns as col>
            if (${col.searchCondition}) {
                predicates.add(${col.searchPredicate});
            }
</#list>
<#if keywordColumns?? && keywordColumns?size gt 0>
            if (StringUtils.hasText(request.getKeyword())) {
                List<Predicate> keywordPredicates = new ArrayList<>();
<#list keywordColumns as col>
                keywordPredicates.add(${col.keywordPredicate});
</#list>
                predicates.add(cb.or(keywordPredicates.toArray(new Predicate[0])));
            }
</#if>
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<${entityName}> page = ${entityName?uncap_first}Repository.findAll(spec, pageable);
        List<${entityName}Response> list = page.getContent().stream()
                .map(this::toResponse)
                .toList();
        return ${entityName}PageResult.of(list, page.getTotalElements(), pageSize, currentPage);
    }

    private ${entityName}Response toResponse(${entityName} entity) {
        ${entityName}Response response = new ${entityName}Response();
        response.setId(entity.getId());
<#list listVisibleColumns as col>
        response.set${col.fieldName?cap_first}(entity.get${col.fieldName?cap_first}());
</#list>
        response.setCreateTime(entity.getCreateTime() == null ? null : entity.getCreateTime().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli());
        return response;
    }

    private static String escapeLike(@Nullable String value) {
        if (value == null) {
            return "";
        }
        return value.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }
}
