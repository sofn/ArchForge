package com.lesofn.archforge.task.internal.web;

import com.lesofn.archforge.task.api.dto.TaskActionRequest;
import com.lesofn.archforge.task.api.dto.TaskCreateRequest;
import com.lesofn.archforge.task.api.dto.TaskResponse;
import com.lesofn.archforge.task.api.dto.TaskDeleteRequest;
import com.lesofn.archforge.task.api.dto.TaskListRequest;
import com.lesofn.archforge.task.api.dto.TaskPageResponse;
import com.lesofn.archforge.task.api.dto.TaskUpdateRequest;
import com.lesofn.archforge.task.internal.service.TaskService;
import com.lesofn.archforge.infrastructure.frame.context.RequestContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import cn.dev33.satoken.annotation.SaCheckPermission;
import com.lesofn.archforge.infrastructure.auth.stp.StpAdminUtil;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Task management REST API */
@Slf4j
@Tag(name = "任务管理")
@RestController
@RequiredArgsConstructor
@RequestMapping("/admin/task")
public class TaskController {

    private final TaskService taskService;

    @Operation(summary = "获取任务列表")
    @SaCheckPermission(value = "task:list", type = StpAdminUtil.TYPE)
    @PostMapping
    public TaskPageResponse<TaskResponse> list(
            RequestContext rc, @RequestBody @Valid TaskListRequest request) {
        return taskService.searchTasks(request);
    }

    @Operation(summary = "创建任务")
    @SaCheckPermission(value = "task:add", type = StpAdminUtil.TYPE)
    @PostMapping("/create")
    public Long create(RequestContext rc, @RequestBody @Valid TaskCreateRequest request) {
        Long uid = request.getUid();
        return taskService.createTask(request, uid != null ? uid : rc.getCurrentUid());
    }

    @Operation(summary = "更新任务")
    @SaCheckPermission(value = "task:edit", type = StpAdminUtil.TYPE)
    @PutMapping("/update")
    public Boolean update(@RequestBody @Valid TaskUpdateRequest request) {
        return taskService.updateTask(request);
    }

    @Operation(summary = "删除任务")
    @SaCheckPermission(value = "task:remove", type = StpAdminUtil.TYPE)
    @PostMapping("/delete")
    public Boolean delete(@RequestBody @Valid TaskDeleteRequest request) {
        return taskService.deleteTask(request.getId());
    }

    @Operation(summary = "开始任务")
    @SaCheckPermission(value = "task:start", type = StpAdminUtil.TYPE)
    @PostMapping("/start")
    public Boolean start(@RequestBody @Valid TaskActionRequest request) {
        return taskService.startTask(request.getId());
    }

    @Operation(summary = "完成任务")
    @SaCheckPermission(value = "task:complete", type = StpAdminUtil.TYPE)
    @PostMapping("/complete")
    public Boolean complete(@RequestBody @Valid TaskActionRequest request) {
        return taskService.completeTask(request.getId());
    }

    @Operation(summary = "取消任务")
    @SaCheckPermission(value = "task:cancel", type = StpAdminUtil.TYPE)
    @PostMapping("/cancel")
    public Boolean cancel(@RequestBody @Valid TaskActionRequest request) {
        return taskService.cancelTask(request.getId());
    }
}
