package ${packageBase}.api.dto;

<#list listVisibleImports as imp>
import ${imp};
</#list>
import org.jspecify.annotations.Nullable;
import lombok.Data;

@Data
@SuppressWarnings("NullAway.Init") // Jackson-populated DTO
public class ${entityName}Response {

    private Long id;

<#list listVisibleColumns as col>
    private <#if !col.required>@Nullable </#if>${col.javaType} ${col.fieldName};
</#list>

    private @Nullable Long createTime;
}
