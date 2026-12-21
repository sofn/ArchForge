package com.lesofn.archforge.server.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@SuppressWarnings("NullAway.Init")
public class WebArticleCreateRequest {

    @NotNull(message = "分类ID不能为空")
    private Long categoryId;

    @NotBlank(message = "标题不能为空")
    @Size(max = 256, message = "标题不能超过256字符")
    private String title;

    @Size(max = 1024, message = "摘要不能超过1024字符")
    private String summary;

    @NotBlank(message = "内容不能为空")
    private String content;

    private Long coverImageFileId;
}
