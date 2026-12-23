package com.lesofn.archforge.task.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.lesofn.archforge.common.auth.UserDirectory;
import com.lesofn.archforge.common.auth.UserDirectory.UserSummary;
import com.lesofn.archforge.infrastructure.security.datascope.DataScopeSpecification;
import com.lesofn.archforge.task.api.domain.Task;
import com.lesofn.archforge.task.api.domain.TaskStatus;
import com.lesofn.archforge.task.api.dto.TaskCreateRequest;
import com.lesofn.archforge.task.api.dto.TaskListRequest;
import com.lesofn.archforge.task.api.dto.TaskPageResponse;
import com.lesofn.archforge.task.api.dto.TaskResponse;
import com.lesofn.archforge.task.api.dto.TaskUpdateRequest;
import com.lesofn.archforge.task.api.errors.TaskErrorCode;
import com.lesofn.archforge.task.api.errors.TaskException;
import com.lesofn.archforge.task.internal.dao.TaskRepository;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

@SuppressWarnings("unchecked")
class TaskServiceTest {

    private static final UserSummary ZHANG = new UserSummary(9L, "张三", 101L);
    private static final UserSummary LI = new UserSummary(4L, "李四", 102L);

    private final TaskRepository taskRepository = mock(TaskRepository.class);
    private final DataScopeSpecification dataScope = mock(DataScopeSpecification.class);
    private final UserDirectory userDirectory = mock(UserDirectory.class);
    private final TaskService service = new TaskService(taskRepository, dataScope, userDirectory);

    @BeforeEach
    void noDataScopeByDefault() {
        when(dataScope.apply(any(Specification.class), any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void createSavesAnOpenTaskForTheOwnerInTheOwnersDepartment() {
        when(userDirectory.findByIds(List.of(9L))).thenReturn(Map.of(9L, ZHANG));
        when(taskRepository.save(any(Task.class))).thenAnswer(invocation -> {
            Task task = invocation.getArgument(0);
            task.setId(41L);
            return task;
        });
        TaskCreateRequest request = new TaskCreateRequest();
        request.setTitle("ship it");
        request.setDescription("by friday");

        assertEquals(41L, service.createTask(request, 9L));

        ArgumentCaptor<Task> saved = ArgumentCaptor.forClass(Task.class);
        verify(taskRepository).save(saved.capture());
        assertEquals("ship it", saved.getValue().getTitle());
        assertEquals(9L, saved.getValue().getUid());
        assertEquals(101L, saved.getValue().getDeptId());
        assertEquals(TaskStatus.CREATED, saved.getValue().getStatus());
    }

    @Test
    void anOwnerThatDoesNotExistIsRejectedBeforeAnythingIsSaved() {
        when(userDirectory.findByIds(List.of(77L))).thenReturn(Map.of());
        TaskCreateRequest request = new TaskCreateRequest();
        request.setTitle("orphan");

        assertError(TaskErrorCode.TASK_OWNER_NOT_FOUND, () -> service.createTask(request, 77L));
        verify(taskRepository, never()).save(any(Task.class));
    }

    @Test
    void aMissingDeletedOrOutOfScopeTaskIsNotFound() {
        when(taskRepository.findOne(any(Specification.class))).thenReturn(Optional.empty());

        assertError(TaskErrorCode.TASK_NOT_EXISTS, () -> service.startTask(5L));
    }

    @Test
    void everyReadAndCommandGoesThroughTheDataScope() {
        Specification<Task> scoped = mock(Specification.class);
        when(dataScope.apply(any(Specification.class), any())).thenReturn(scoped);
        when(taskRepository.findOne(scoped)).thenReturn(Optional.of(openTask()));
        when(taskRepository.findAll(eq(scoped), any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));

        service.startTask(3L);
        service.searchTasks(new TaskListRequest());

        verify(taskRepository).findOne(scoped);
        verify(taskRepository).findAll(eq(scoped), any(Pageable.class));
    }

    @Test
    void lifecycleCommandsPersistTheNewState() {
        Task task = openTask();
        when(taskRepository.findOne(any(Specification.class))).thenReturn(Optional.of(task));

        assertTrue(service.startTask(3L));
        assertEquals(TaskStatus.IN_PROGRESS, task.getStatus());
        assertTrue(service.completeTask(3L));
        assertEquals(TaskStatus.COMPLETED, task.getStatus());
        verify(taskRepository, times(2)).saveAndFlush(task);
    }

    @Test
    void cancelAndDeleteWorkOnOpenTasks() {
        Task cancelled = openTask();
        Task deleted = openTask();
        when(taskRepository.findOne(any(Specification.class))).thenReturn(Optional.of(cancelled), Optional.of(deleted));

        assertTrue(service.cancelTask(1L));
        assertTrue(service.deleteTask(2L));

        assertEquals(TaskStatus.CANCELLED, cancelled.getStatus());
        assertTrue(deleted.getDeleted());
    }

    @Test
    void updateRenamesAndMovesTheTaskToTheNewOwnersDepartment() {
        Task task = openTask();
        when(taskRepository.findOne(any(Specification.class))).thenReturn(Optional.of(task));
        when(userDirectory.findByIds(List.of(4L))).thenReturn(Map.of(4L, LI));

        assertTrue(service.updateTask(updateRequest(0L, "new", 4L)));

        assertEquals("new", task.getTitle());
        assertEquals(4L, task.getUid());
        assertEquals(102L, task.getDeptId());
        verify(taskRepository).saveAndFlush(task);
    }

    @Test
    void anUpdateFromAStaleEditorIsAConflictAndChangesNothing() {
        Task task = openTask();
        when(taskRepository.findOne(any(Specification.class))).thenReturn(Optional.of(task));

        assertError(TaskErrorCode.TASK_VERSION_CONFLICT, () -> service.updateTask(updateRequest(7L, "new", null)));

        assertEquals("old", task.getTitle());
        verify(taskRepository, never()).saveAndFlush(any(Task.class));
    }

    @Test
    void aSaveThatLosesTheRaceIsAConflict() {
        when(taskRepository.findOne(any(Specification.class))).thenReturn(Optional.of(openTask()));
        when(taskRepository.saveAndFlush(any(Task.class))).thenThrow(new OptimisticLockingFailureException("stale"));

        assertError(TaskErrorCode.TASK_VERSION_CONFLICT, () -> service.startTask(3L));
    }

    @Test
    void searchDefaultsThePageCapsItsSizeAndNamesTheOwnersInOneLookup() {
        Task mine = openTask();
        mine.setId(11L);
        LocalDateTime created = LocalDateTime.of(2026, 10, 8, 12, 0);
        mine.setCreateTime(created);
        Task orphan = Task.create("orphan", null, 77L, null);
        when(taskRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(mine, orphan), PageRequest.of(0, 100), 2));
        when(userDirectory.findByIds(List.of(9L, 77L))).thenReturn(Map.of(9L, ZHANG));
        TaskListRequest request = new TaskListRequest();
        request.setCurrentPage(0);
        request.setPageSize(5000);
        request.setStatus("NOT_A_STATUS");

        TaskPageResponse<TaskResponse> page = service.searchTasks(request);

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(taskRepository).findAll(any(Specification.class), pageable.capture());
        assertEquals(0, pageable.getValue().getPageNumber());
        assertEquals(100, pageable.getValue().getPageSize());
        TaskResponse row = page.getList().get(0);
        assertEquals(11L, row.getId());
        assertEquals("CREATED", row.getStatus());
        assertEquals("待处理", row.getStatusLabel());
        assertEquals("张三", row.getOwnerName());
        assertEquals(0L, row.getVersion());
        assertEquals(created.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), row.getCreateTime());
        assertNull(page.getList().get(1).getOwnerName());
        assertEquals(2L, page.getTotal());
        verify(userDirectory, times(1)).findByIds(any());
    }

    private static Task openTask() {
        return Task.create("old", null, 9L, 101L);
    }

    private static TaskUpdateRequest updateRequest(long version, String title, @Nullable Long uid) {
        TaskUpdateRequest request = new TaskUpdateRequest();
        request.setId(8L);
        request.setVersion(version);
        request.setTitle(title);
        request.setUid(uid);
        return request;
    }

    private static void assertError(TaskErrorCode expected, Executable action) {
        TaskException e = assertThrows(TaskException.class, action);
        assertEquals(expected.getCode(), e.getErrorInfo().getCode());
    }
}
