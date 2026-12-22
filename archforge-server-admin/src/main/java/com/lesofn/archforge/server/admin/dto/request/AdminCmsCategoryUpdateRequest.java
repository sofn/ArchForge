package com.lesofn.archforge.server.admin.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@SuppressWarnings("NullAway.Init")
public class AdminCmsCategoryUpdateRequest {

    @NotNull(message = "分类ID不能为空")
    private Long id;

    @NotBlank(message = "分类名称不能为空")
    @Size(max = 128, message = "分类名称不能超过128字符")
    private String name;

    @NotBlank(message = "URL标识不能为空")
    @Size(max = 128, message = "URL标识不能超过128字符")
    @Pattern(regexp = "^(?![a-z0-9-]{0,127}--)[a-z0-9](?:[a-z0-9-]{0,126}[a-z0-9])?$",
            message = "URL标识仅允许小写字母、数字和中划线")
    private String slug;

    @Builder.Default
    private Integer sortOrder = 0;

    @Min(value = 0, message = "状态值只能为 0 或 1")
    @Max(value = 1, message = "状态值只能为 0 或 1")
    @Builder.Default
    private Integer status = 1;
}
