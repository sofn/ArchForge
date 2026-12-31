package com.lesofn.archforge.server.admin.service.scheduler;

import com.github.kagkarlsson.scheduler.ScheduledExecution;
import com.github.kagkarlsson.scheduler.SchedulerClient;
import com.github.kagkarlsson.scheduler.exceptions.TaskInstanceCurrentlyExecutingException;
import com.lesofn.archforge.user.api.service.SysScheduledJobService;
import com.lesofn.archforge.user.api.scheduler.SchedulerJobRuntime;
import com.lesofn.archforge.user.api.domain.SysScheduledJob;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

/**
 * Reconciles {@code scheduled_tasks} with {@code sys_scheduled_job} after startup: every
 * non-deleted row gets its schedule re-asserted (idempotent), and runtime instances whose job row
 * is gone are cancelled.
 *
 * <p>
 * This is what makes admin edits survive restarts and keeps the two stores from drifting —
 * the equivalent of Quartz's {@code overwrite-existing-jobs: true} plus a garbage collection pass.
 *
 * @author sofn
 */
@Slf4j
@ConditionalOnProperty(prefix = "arch-forge.scheduler", name = "enabled", havingValue = "true", matchIfMissing = true)
@Component
public class SchedulerStartupSync {

    private final SysScheduledJobService jobService;
    private final SchedulerClient schedulerClient;
    private final SchedulerJobRuntime jobRuntime;

    public SchedulerStartupSync(
            SysScheduledJobService jobService,
            SchedulerClient schedulerClient,
            SchedulerJobRuntime jobRuntime) {
        this.jobService = jobService;
        this.schedulerClient = schedulerClient;
        this.jobRuntime = jobRuntime;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void syncAll() {
        int synced = 0;
        int deferred = 0;
        for (SysScheduledJob job : jobService.listAll()) {
            if (Boolean.TRUE.equals(job.getDeleted())) {
                continue;
            }
            try {
                jobRuntime.syncSchedule(job);
                synced++;
            } catch (TaskInstanceCurrentlyExecutingException e) {
                // Another node owns this execution. Startup must not interrupt or overwrite it.
                deferred++;
                log.info("Scheduler startup sync: job {} is executing on another node; retaining its schedule", job.getId());
            }
        }

        List<ScheduledExecution<Object>> instances = schedulerClient.getScheduledExecutionsForTask(
                SchedulerConfig.ADMIN_JOB_TASK_NAME);
        int cancelled = 0;
        for (ScheduledExecution<Object> execution : instances) {
            Long jobId = JobInvocationData.parseJobId(execution.getTaskInstance());
            boolean known = jobId != null && jobService.existsActive(jobId);
            if (!known) {
                schedulerClient.cancel(execution.getTaskInstance());
                cancelled++;
            }
        }
        log.info("Scheduler startup sync: {} jobs reconciled, {} orphan instances cancelled, {} executing instances deferred",
                synced, cancelled, deferred);
    }
}
