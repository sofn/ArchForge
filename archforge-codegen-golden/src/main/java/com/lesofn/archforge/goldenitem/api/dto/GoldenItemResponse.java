package com.lesofn.archforge.goldenitem.api.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import lombok.Data;

@Data
@SuppressWarnings("NullAway.Init") // Jackson-populated DTO
public class GoldenItemResponse {

    private Long id;

    private String name;
    private Long quantity;
    private @Nullable BigDecimal price;
    private @Nullable Boolean active;
    private @Nullable LocalDate dueDate;
    private @Nullable LocalDateTime happenedAt;
    private String state;
    private @Nullable UUID externalId;
    private @Nullable OffsetDateTime seenAt;
    private @Nullable String[] labels;

    private @Nullable Long createTime;
}
