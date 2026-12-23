package com.lesofn.archforge.task.internal.dao;

import com.lesofn.archforge.task.api.domain.Task;
import com.lesofn.archforge.task.api.domain.TaskStatus;
import java.util.Collection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface TaskRepository extends JpaRepository<Task, Long>, JpaSpecificationExecutor<Task> {

    long countByDeletedFalse();

    long countByUidAndStatusInAndDeletedFalse(long uid, Collection<TaskStatus> statuses);
}
