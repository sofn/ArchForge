package com.lesofn.archforge.goldenitem.api.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
import java.time.OffsetDateTime;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;
import lombok.Data;

@Data
@SuppressWarnings("NullAway.Init") // Jackson-populated DTO
public class GoldenItemCreateRequest {

    @NotBlank(message = "Name不能为空")
    @Size(max = 64, message = "Name长度不能超过64")
    private String name;
    private @Nullable String summary;
    @NotNull(message = "Quantity不能为空")
    private Long quantity;
    private @Nullable BigDecimal price;
    private @Nullable Boolean active;
    private @Nullable LocalDate dueDate;
    private @Nullable LocalDateTime happenedAt;
    @NotBlank(message = "State不能为空")
    private String state;
    private @Nullable String payload;
    private @Nullable UUID externalId;
    private @Nullable OffsetDateTime seenAt;
    private @Nullable String[] labels;
}
