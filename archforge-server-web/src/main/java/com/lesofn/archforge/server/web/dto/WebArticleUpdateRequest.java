package com.lesofn.archforge.server.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;
import org.jspecify.annotations.Nullable;

/** An author's changes to their own draft or rejected article. The slug is not theirs to change. */
@Data
@SuppressWarnings("NullAway.Init")
public class WebArticleUpdateRequest {

    /** The version the editor loaded; a different stored version means someone else saved first. */
    @NotNull(message = "版本号不能为空")
    private Long version;

    @NotNull(message = "分类ID不能为空")
    private Long categoryId;

    @NotBlank(message = "标题不能为空")
    @Size(max = 256, message = "标题不能超过256字符")
    private String title;

    @Size(max = 1024, message = "摘要不能超过1024字符")
    private @Nullable String summary;

    @NotBlank(message = "内容不能为空")
    private String content;

    private @Nullable Long coverImageFileId;
}
