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
public class WebArticleSummaryResponse {

    private Long id;
    private @Nullable String title;
    private String slug;
    private @Nullable String summary;
    private @Nullable Long coverImageFileId;
    private String coverImageUrl;
    private String categoryName;
    private @Nullable LocalDateTime publishTime;
}
