package ${packageBase}.api.dto;

<#list imports as imp>
import ${imp};
</#list>
<#list validatorImports as imp>
import ${imp};
</#list>
<#if hasOptionalColumns>
import org.jspecify.annotations.Nullable;
</#if>
import lombok.Data;

@Data
@SuppressWarnings("NullAway.Init") // Jackson-populated DTO
public class ${entityName}CreateRequest {

<#list columns as col>
<#list col.validatorAnnotations as anno>
    ${anno}
</#list>
    private <#if !col.required>@Nullable </#if>${col.javaType} ${col.fieldName};
</#list>
}
