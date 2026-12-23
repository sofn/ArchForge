package com.lesofn.archforge.task.internal.service;

import static com.lesofn.archforge.task.api.errors.TaskErrorCode.TASK_NOT_EXISTS;
import static com.lesofn.archforge.task.api.errors.TaskErrorCode.TASK_OWNER_NOT_FOUND;
import static com.lesofn.archforge.task.api.errors.TaskErrorCode.TASK_VERSION_CONFLICT;

import com.lesofn.archforge.common.auth.UserDirectory;
import com.lesofn.archforge.common.auth.UserDirectory.UserSummary;
import com.lesofn.archforge.common.repository.BaseEntity_;
import com.lesofn.archforge.common.utils.query.QueryHelp;
import com.lesofn.archforge.infrastructure.security.datascope.DataPermission;
import com.lesofn.archforge.infrastructure.security.datascope.DataScopeContextHolder;
import com.lesofn.archforge.infrastructure.security.datascope.DataScopeSpecification;
import com.lesofn.archforge.task.api.domain.Task;
import com.lesofn.archforge.task.api.domain.TaskStatus;
import com.lesofn.archforge.task.api.domain.Task_;
import com.lesofn.archforge.task.api.dto.TaskCreateRequest;
import com.lesofn.archforge.task.api.dto.TaskListRequest;
import com.lesofn.archforge.task.api.dto.TaskPageResponse;
import com.lesofn.archforge.task.api.dto.TaskResponse;
import com.lesofn.archforge.task.api.dto.TaskUpdateRequest;
import com.lesofn.archforge.task.api.errors.TaskException;
import com.lesofn.archforge.task.api.service.TaskStats;
import com.lesofn.archforge.task.internal.dao.TaskQuery;
import com.lesofn.archforge.task.internal.dao.TaskRepository;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * Task application service. Every method runs inside the caller's data scope ({@code @DataPermission}): a task
 * outside it is not listed, and reads as "not found" to every command.
 */
@Service
@RequiredArgsConstructor
public class TaskService implements TaskStats {

    private static final int MAX_PAGE_SIZE = 100;

    private final TaskRepository taskRepository;
    private final DataScopeSpecification dataScopeSpecification;
    private final UserDirectory userDirectory;

    @Transactional
    public Long createTask(TaskCreateRequest request, long ownerUid) {
        UserSummary owner = requireOwner(ownerUid);
        Task task = Task.create(request.getTitle(), request.getDescription(), owner.id(), owner.deptId());
        return taskRepository.save(task).getId();
    }

    @Transactional
    @DataPermission(userAlias = "uid")
    public Boolean updateTask(TaskUpdateRequest request) {
        Task task = load(request.getId());
        if (!task.getVersion().equals(request.getVersion())) {
            throw new TaskException(TASK_VERSION_CONFLICT);
        }
        task.updateInfo(request.getTitle(), request.getDescription());
        Long uid = request.getUid();
        if (uid != null && uid != task.getUid()) {
            UserSummary owner = requireOwner(uid);
            task.reassign(owner.id(), owner.deptId());
        }
        return save(task);
    }

    @Transactional
    @DataPermission(userAlias = "uid")
    public Boolean deleteTask(Long id) {
        Task task = load(id);
        task.softDelete();
        return save(task);
    }

    @Transactional
    @DataPermission(userAlias = "uid")
    public Boolean startTask(Long id) {
        Task task = load(id);
        task.start();
        return save(task);
    }

    @Transactional
    @DataPermission(userAlias = "uid")
    public Boolean completeTask(Long id) {
        Task task = load(id);
        task.complete();
        return save(task);
    }

    @Transactional
    @DataPermission(userAlias = "uid")
    public Boolean cancelTask(Long id) {
        Task task = load(id);
        task.cancel();
        return save(task);
    }

    @Transactional(readOnly = true)
    @DataPermission(userAlias = "uid")
    public TaskPageResponse<TaskResponse> searchTasks(TaskListRequest request) {
        int currentPage = request.getCurrentPage() != null && request.getCurrentPage() > 0
                ? request.getCurrentPage()
                : 1;
        int pageSize = request.getPageSize() != null && request.getPageSize() > 0
                ? Math.min(request.getPageSize(), MAX_PAGE_SIZE)
                : 10;

        TaskQuery criteria = new TaskQuery();
        criteria.setTitle(request.getTitle());
        criteria.setStatus(parseStatus(request.getStatus()));
        criteria.setUid(request.getUid());

        Page<Task> page = taskRepository.findAll(scoped((root, query, cb) -> QueryHelp.getPredicate(root, criteria, cb)),
                PageRequest.of(currentPage - 1, pageSize));
        Map<Long, UserSummary> owners = userDirectory.findByIds(page.getContent().stream().map(Task::getUid).distinct()
                .toList());
        List<TaskResponse> list = page.getContent().stream()
                .map(task -> toResponse(task, owners.get(task.getUid())))
                .toList();
        return TaskPageResponse.of(list, page.getTotalElements(), pageSize, currentPage);
    }

    @Override
    public long countNotDeleted() {
        return taskRepository.countByDeletedFalse();
    }

    @Override
    public long countOpenOwnedBy(long uid) {
        return taskRepository.countByUidAndStatusInAndDeletedFalse(uid, List.of(TaskStatus.CREATED,
                TaskStatus.IN_PROGRESS));
    }

    /** The task, if it exists, is not deleted and is inside the caller's data scope. */
    private Task load(Long id) {
        Specification<Task> byId = (root, query, cb) -> cb.and(cb.equal(root.get(Task_.id), id), cb.isFalse(root.get(
                BaseEntity_.deleted)));
        return taskRepository.findOne(scoped(byId)).orElseThrow(() -> new TaskException(TASK_NOT_EXISTS));
    }

    private Specification<Task> scoped(Specification<Task> spec) {
        return dataScopeSpecification.apply(spec, DataScopeContextHolder.get());
    }

    /** Flushes now, so a concurrent save by someone else surfaces here as a task error and not as a 500 at commit. */
    private Boolean save(Task task) {
        try {
            taskRepository.saveAndFlush(task);
        } catch (OptimisticLockingFailureException e) {
            throw new TaskException(TASK_VERSION_CONFLICT);
        }
        return true;
    }

    private UserSummary requireOwner(long uid) {
        UserSummary owner = userDirectory.findByIds(List.of(uid)).get(uid);
        if (owner == null) {
            throw new TaskException(TASK_OWNER_NOT_FOUND);
        }
        return owner;
    }

    private TaskResponse toResponse(Task task, @Nullable UserSummary owner) {
        TaskResponse response = new TaskResponse();
        response.setId(task.getId());
        response.setTitle(task.getTitle());
        response.setDescription(task.getDescription());
        response.setStatus(task.getStatus().name());
        response.setStatusLabel(task.getStatus().getLabel());
        response.setUid(task.getUid());
        response.setOwnerName(owner != null ? owner.displayName() : null);
        response.setVersion(task.getVersion());
        response.setCreateTime(toEpochMilli(task.getCreateTime()));
        return response;
    }

    private @Nullable Long toEpochMilli(java.time.@Nullable LocalDateTime dateTime) {
        if (dateTime == null) {
            return null;
        }
        return dateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    private @Nullable TaskStatus parseStatus(@Nullable String status) {
        if (!StringUtils.hasText(status)) {
            return null;
        }
        try {
            return TaskStatus.valueOf(status);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
