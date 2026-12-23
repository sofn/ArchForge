package com.lesofn.archforge.task.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import org.jspecify.annotations.Nullable;

/** Create task request */
@Data
@SuppressWarnings("NullAway.Init") // Jackson/JPA-populated DTO
public class TaskCreateRequest {

    @NotBlank(message = "任务标题不能为空")
    @Size(max = 255, message = "任务标题不能超过255个字符")
    private String title;

    @Size(max = 255, message = "任务描述不能超过255个字符")
    private @Nullable String description;

    private @Nullable Long uid;
}
