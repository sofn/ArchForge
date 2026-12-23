package com.lesofn.archforge.task.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;
import org.jspecify.annotations.Nullable;

/** Update task request */
@Data
@SuppressWarnings("NullAway.Init") // Jackson/JPA-populated DTO
public class TaskUpdateRequest {

    @NotNull(message = "任务ID不能为空")
    private Long id;

    /** The version the editor loaded; a different stored version means someone else saved first. */
    @NotNull(message = "版本号不能为空")
    private Long version;

    @NotBlank(message = "任务标题不能为空")
    @Size(max = 255, message = "任务标题不能超过255个字符")
    private String title;

    @Size(max = 255, message = "任务描述不能超过255个字符")
    private @Nullable String description;

    private @Nullable Long uid;
}
