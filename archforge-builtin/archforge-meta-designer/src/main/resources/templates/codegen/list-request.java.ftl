package ${packageBase}.api.dto;

<#list searchableImports as imp>
import ${imp};
</#list>
import org.jspecify.annotations.Nullable;
import lombok.Data;

@Data
@SuppressWarnings("NullAway.Init") // Jackson-populated DTO
public class ${entityName}ListRequest {

    private Integer currentPage = 1;

    private Integer pageSize = 10;

    private @Nullable String keyword;

<#list searchableColumns as col>
    <#if col.rangeSearch>
    private @Nullable ${col.javaType} ${col.fieldName}Start;

    private @Nullable ${col.javaType} ${col.fieldName}End;
    <#else>
    private @Nullable ${col.javaType} ${col.fieldName};
    </#if>
</#list>
}
