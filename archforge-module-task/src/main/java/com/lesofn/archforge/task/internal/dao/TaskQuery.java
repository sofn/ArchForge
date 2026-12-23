package com.lesofn.archforge.task.internal.dao;

import com.lesofn.archforge.common.annotation.Query;
import com.lesofn.archforge.task.api.domain.TaskStatus;
import lombok.Data;
import org.jspecify.annotations.Nullable;

/**
 * List filter for {@link com.lesofn.archforge.task.api.domain.Task}. Each field is one condition; a null or blank
 * field is no condition. Kept apart from the request type so a caller cannot set {@code deleted}.
 */
@Data
public class TaskQuery {

    @Query(type = Query.Type.INNER_LIKE)
    private @Nullable String title;

    @Query
    private @Nullable TaskStatus status;

    @Query
    private @Nullable Long uid;

    @Query
    private Boolean deleted = false;
}
