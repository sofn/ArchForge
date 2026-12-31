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
import ${packageBase}.internal.dao.${entityName}Query;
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
public class ${entityName}Service {

    private final ${entityName}Repository ${entityName?uncap_first}Repository;
    private final DataScopeSpecification dataScopeSpecification;

    @DataPermission(userAlias = "${ownerField}", deptAlias = "${departmentField}")
    public Optional<${entityName}> getById(Long id) {
        Specification<${entityName}> byId = (root, query, cb) -> cb.and(cb.equal(root.get("id"), id),
                cb.isFalse(root.get("deleted")));
        return ${entityName?uncap_first}Repository.findOne(scoped(byId));
    }

    @DataPermission(userAlias = "${ownerField}", deptAlias = "${departmentField}")
    public ${entityName} findById(Long id) {
        return getById(id).orElseThrow(() -> new ${entityName}Exception(${entityName}ErrorCode.${entityName?upper_case}_NOT_EXISTS));
    }

    @DataPermission(userAlias = "${ownerField}", deptAlias = "${departmentField}")
    public ${entityName}Response detail(Long id) {
        return toResponse(findById(id));
    }

    @Transactional
    @DataPermission(userAlias = "${ownerField}", deptAlias = "${departmentField}")
    public Long create(${entityName}CreateRequest request) {
        ${entityName} entity = ${entityName}.create(request);
        LoginContext.findAdminUser().ifPresent(user -> entity.setCreatorId(user.getUserId()));
        ${entityName} saved = ${entityName?uncap_first}Repository.saveAndFlush(entity);
        findById(saved.getId());
        return saved.getId();
    }

    @Transactional
    @DataPermission(userAlias = "${ownerField}", deptAlias = "${departmentField}")
    public Boolean update(${entityName}UpdateRequest request) {
        ${entityName} entity = findById(request.getId());
        entity.updateFrom(request);
        ${entityName?uncap_first}Repository.saveAndFlush(entity);
        findById(entity.getId());
        return true;
    }

    @Transactional
    @DataPermission(userAlias = "${ownerField}", deptAlias = "${departmentField}")
    public Boolean delete(Long id) {
        ${entityName} entity = findById(id);
        entity.softDelete();
        ${entityName?uncap_first}Repository.save(entity);
        return true;
    }

    @DataPermission(userAlias = "${ownerField}", deptAlias = "${departmentField}")
    public ${entityName}PageResult<${entityName}Response> list(${entityName}ListRequest request) {
        int currentPage = request.getCurrentPage() != null && request.getCurrentPage() > 0
                ? request.getCurrentPage()
                : 1;
        int pageSize = request.getPageSize() != null && request.getPageSize() > 0
                ? Math.min(request.getPageSize(), 100)
                : 10;
        Pageable pageable = PageRequest.of(currentPage - 1, pageSize);

        ${entityName}Query criteria = ${entityName}Query.from(request);
        Specification<${entityName}> spec = (root, query, cb) -> QueryHelp.getPredicate(root, criteria, cb);

        Page<${entityName}> page = ${entityName?uncap_first}Repository.findAll(scoped(spec), pageable);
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


    private Specification<${entityName}> scoped(Specification<${entityName}> spec) {
        DataScopeContext context = DataScopeContextHolder.get();
        if (context == null || context.getDataScope() == null || context.getDataScope() == DataScopeEnum.ALL) {
            return spec;
        }
        DataScopeContext mapped = DataScopeContext.builder()
                .dataScope(<#if hasDepartmentColumn>context.getDataScope()<#else>DataScopeEnum.ONLY_SELF</#if>)
                .userId(context.getUserId())
                .deptId(context.getDeptId())
                .customDeptIds(context.getCustomDeptIds())
                .userAlias("${ownerField}")
                .deptAlias("${departmentField}")
                .build();
        return dataScopeSpecification.apply(spec, mapped);
    }
}
