package ${packageBase}.internal.dao;

import ${packageBase}.api.dto.${entityName}ListRequest;
import com.lesofn.archforge.common.annotation.Query;
<#list searchableImports as imp>
import ${imp};
</#list>
import lombok.Data;
import org.jspecify.annotations.Nullable;

/** Internal typed criteria; clients cannot override logical deletion. */
@Data
public class ${entityName}Query {

    @Query
    private Boolean deleted = false;

<#if keywordColumns?size gt 0>
    @Query(blurry = "<#list keywordColumns as col>${col.fieldName}<#sep>,</#list>")
    private @Nullable String keyword;

</#if>
<#list searchableColumns as col>
<#if col.rangeSearch>
    @Query(propName = "${col.fieldName}", type = Query.Type.GREATER_THAN_OR_EQUAL)
    private @Nullable ${col.javaType} ${col.fieldName}Start;

    @Query(propName = "${col.fieldName}", type = Query.Type.LESS_THAN_OR_EQUAL)
    private @Nullable ${col.javaType} ${col.fieldName}End;
<#else>
    @Query<#if col.likeSearch>(type = Query.Type.INNER_LIKE)</#if>
    private @Nullable ${col.javaType} ${col.fieldName};
</#if>

</#list>
    public static ${entityName}Query from(${entityName}ListRequest request) {
        ${entityName}Query criteria = new ${entityName}Query();
<#if keywordColumns?size gt 0>
        criteria.setKeyword(request.getKeyword());
</#if>
<#list searchableColumns as col>
<#if col.rangeSearch>
        criteria.set${col.fieldName?cap_first}Start(request.get${col.fieldName?cap_first}Start());
        criteria.set${col.fieldName?cap_first}End(request.get${col.fieldName?cap_first}End());
<#else>
        criteria.set${col.fieldName?cap_first}(request.get${col.fieldName?cap_first}());
</#if>
</#list>
        return criteria;
    }
}
