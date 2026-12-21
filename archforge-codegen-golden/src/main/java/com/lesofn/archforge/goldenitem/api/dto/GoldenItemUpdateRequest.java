package com.lesofn.archforge.goldenitem.api.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
import java.time.OffsetDateTime;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;
import lombok.Data;

@Data
@SuppressWarnings("NullAway.Init") // Jackson-populated DTO
public class GoldenItemUpdateRequest {

    private Long id;

    @Size(max = 64, message = "Name长度不能超过64")
    private @Nullable String name;
    private @Nullable String summary;
    private @Nullable Long quantity;
    private @Nullable BigDecimal price;
    private @Nullable Boolean active;
    private @Nullable LocalDate dueDate;
    private @Nullable LocalDateTime happenedAt;
    private @Nullable String state;
    private @Nullable String payload;
    private @Nullable UUID externalId;
    private @Nullable OffsetDateTime seenAt;
    private @Nullable String[] labels;
}
