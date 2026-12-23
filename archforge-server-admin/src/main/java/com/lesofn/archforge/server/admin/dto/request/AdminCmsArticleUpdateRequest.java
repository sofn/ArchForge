package com.lesofn.archforge.server.admin.dto.request;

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
public class AdminCmsArticleUpdateRequest {

    @NotNull(message = "文章ID不能为空")
    private Long id;

    /** The version the editor loaded; a different stored version means someone else saved first. */
    @NotNull(message = "版本号不能为空")
    private Long version;

    @NotNull(message = "分类ID不能为空")
    private Long categoryId;

    @NotBlank(message = "文章标题不能为空")
    @Size(max = 256, message = "文章标题不能超过256字符")
    private String title;

    @NotBlank(message = "URL标识不能为空")
    @Size(max = 256, message = "URL标识不能超过256字符")
    @Pattern(regexp = "^(?!me$)(?![a-z0-9-]{0,255}--)[a-z0-9](?:[a-z0-9-]{0,254}[a-z0-9])?$",
            message = "URL标识仅允许小写字母、数字和中划线，且不能为保留词 me")
    private String slug;

    @Size(max = 1024, message = "文章摘要不能超过1024字符")
    private String summary;

    @NotBlank(message = "文章内容不能为空")
    private String content;

    private Long coverImageFileId;
}
