package com.lesofn.archforge.server.admin.dto.request;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
@SuppressWarnings("NullAway.Init")
public class AdminCmsArticlePublishRequest {

    /** The version the reviewer read; a stale one means the author saved after the review. */
    @NotNull(message = "版本号不能为空")
    private Long version;
}
