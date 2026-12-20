package ${packageBase}.dto;

<#list imports as imp>
import ${imp};
</#list>
<#list validatorImports as imp>
<#if !imp?ends_with("NotNull") && !imp?ends_with("NotBlank")>
import ${imp};
</#if>
</#list>
import lombok.Data;

@Data
public class ${entityName}UpdateRequest {

    private Long id;

<#list columns as col>
<#list col.validatorAnnotations as anno>
<#if !anno?starts_with("@NotNull") && !anno?starts_with("@NotBlank")>
    ${anno}
</#if>
</#list>
    private ${col.javaType} ${col.fieldName};
</#list>
}
