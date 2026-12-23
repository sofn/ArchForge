package com.lesofn.archforge.server.admin.dto.request;

import jakarta.validation.constraints.Future;
import java.time.LocalDateTime;
import lombok.Data;
import org.jspecify.annotations.Nullable;

@Data
public class AdminCmsArticleScheduleRequest {

    /** When the draft publishes itself; null cancels the schedule. */
    @Future(message = "计划发布时间必须晚于当前时间")
    private @Nullable LocalDateTime publishAt;
}
