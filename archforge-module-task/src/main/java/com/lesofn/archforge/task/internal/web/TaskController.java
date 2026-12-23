package com.lesofn.archforge.task.internal.web;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.lesofn.archforge.infrastructure.annotation.Log;
import com.lesofn.archforge.infrastructure.annotation.RepeatSubmit;
import com.lesofn.archforge.infrastructure.auth.LoginContext;
import com.lesofn.archforge.infrastructure.auth.stp.StpAdminUtil;
import com.lesofn.archforge.task.api.dto.TaskActionRequest;
import com.lesofn.archforge.task.api.dto.TaskCreateRequest;
import com.lesofn.archforge.task.api.dto.TaskDeleteRequest;
import com.lesofn.archforge.task.api.dto.TaskListRequest;
import com.lesofn.archforge.task.api.dto.TaskPageResponse;
import com.lesofn.archforge.task.api.dto.TaskResponse;
import com.lesofn.archforge.task.api.dto.TaskUpdateRequest;
import com.lesofn.archforge.task.internal.service.TaskService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Task management REST API. {@code @Log} takes the module name from {@code @Tag} and the summary from
 * {@code @Operation}.
 */
@Tag(name = "任务管理")
@RestController
@RequiredArgsConstructor
@RequestMapping("/admin/task")
public class TaskController {

    private final TaskService taskService;

    @Operation(summary = "获取任务列表")
    @SaCheckPermission(value = "task:list", type = StpAdminUtil.TYPE)
    @PostMapping
    public TaskPageResponse<TaskResponse> list(@RequestBody @Valid TaskListRequest request) {
        return taskService.searchTasks(request);
    }

    @Operation(summary = "创建任务")
    @Log
    @RepeatSubmit
    @SaCheckPermission(value = "task:add", type = StpAdminUtil.TYPE)
    @PostMapping("/create")
    public Long create(@RequestBody @Valid TaskCreateRequest request) {
        Long uid = request.getUid();
        return taskService.createTask(request, uid != null ? uid : LoginContext.getAdminUserId());
    }

    @Operation(summary = "更新任务")
    @Log
    @SaCheckPermission(value = "task:edit", type = StpAdminUtil.TYPE)
    @PutMapping("/update")
    public Boolean update(@RequestBody @Valid TaskUpdateRequest request) {
        return taskService.updateTask(request);
    }

    @Operation(summary = "删除任务")
    @Log
    @SaCheckPermission(value = "task:remove", type = StpAdminUtil.TYPE)
    @PostMapping("/delete")
    public Boolean delete(@RequestBody @Valid TaskDeleteRequest request) {
        return taskService.deleteTask(request.getId());
    }

    @Operation(summary = "开始任务")
    @Log
    @SaCheckPermission(value = "task:start", type = StpAdminUtil.TYPE)
    @PostMapping("/start")
    public Boolean start(@RequestBody @Valid TaskActionRequest request) {
        return taskService.startTask(request.getId());
    }

    @Operation(summary = "完成任务")
    @Log
    @SaCheckPermission(value = "task:complete", type = StpAdminUtil.TYPE)
    @PostMapping("/complete")
    public Boolean complete(@RequestBody @Valid TaskActionRequest request) {
        return taskService.completeTask(request.getId());
    }

    @Operation(summary = "取消任务")
    @Log
    @SaCheckPermission(value = "task:cancel", type = StpAdminUtil.TYPE)
    @PostMapping("/cancel")
    public Boolean cancel(@RequestBody @Valid TaskActionRequest request) {
        return taskService.cancelTask(request.getId());
    }
}
