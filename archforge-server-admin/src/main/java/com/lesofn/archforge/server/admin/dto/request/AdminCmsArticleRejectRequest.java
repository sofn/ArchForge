package com.lesofn.archforge.server.admin.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
@SuppressWarnings("NullAway.Init")
public class AdminCmsArticleRejectRequest {

    /** Shown to the author next to the article. */
    @NotBlank(message = "退回原因不能为空")
    @Size(max = 500, message = "退回原因不能超过500字符")
    private String reason;
}
