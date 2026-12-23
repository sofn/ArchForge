package com.lesofn.archforge.server.web.dto;

import java.time.LocalDateTime;
import org.jspecify.annotations.Nullable;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@SuppressWarnings("NullAway.Init")
public class WebArticleDetailResponse {

    private Long id;
    private @Nullable String title;
    private String slug;
    private @Nullable String summary;
    private String content;
    private @Nullable Long coverImageFileId;
    private String coverImageUrl;
    private @Nullable Long categoryId;
    private @Nullable String categoryName;
    private @Nullable String categorySlug;
    private @Nullable LocalDateTime publishTime;
    private LocalDateTime createTime;
    /** CmsArticleStatus code (spec/enums.yaml). */
    private Integer status;
    private @Nullable String rejectReason;
    /** Send it back with an update. */
    private Long version;
}
