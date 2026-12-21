package com.lesofn.archforge.goldenitem.api.dto;

import java.time.LocalDate;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import lombok.Data;

@Data
@SuppressWarnings("NullAway.Init") // Jackson-populated DTO
public class GoldenItemListRequest {

    private Integer currentPage = 1;

    private Integer pageSize = 10;

    private @Nullable String keyword;

    private @Nullable String name;
    private @Nullable String summary;
    private @Nullable Long quantity;
    private @Nullable Boolean active;
    private @Nullable LocalDate dueDate;
    private @Nullable String state;
    private @Nullable UUID externalId;
}
