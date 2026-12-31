package com.lesofn.archforge.server.admin.service.scheduler;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.github.kagkarlsson.scheduler.ScheduledExecution;
import com.github.kagkarlsson.scheduler.SchedulerClient;
import com.github.kagkarlsson.scheduler.exceptions.TaskInstanceCurrentlyExecutingException;
import com.github.kagkarlsson.scheduler.task.TaskInstance;
import com.lesofn.archforge.user.api.domain.SysScheduledJob;
import com.lesofn.archforge.user.api.scheduler.SchedulerJobRuntime;
import com.lesofn.archforge.user.api.service.SysScheduledJobService;
import java.util.List;
import org.junit.jupiter.api.Test;

class SchedulerStartupSyncTest {

    @Test
    void anExecutingJobDoesNotAbortOtherStartupReconciliation() {
        SysScheduledJobService jobs = mock(SysScheduledJobService.class);
        SchedulerClient client = mock(SchedulerClient.class);
        SchedulerJobRuntime runtime = mock(SchedulerJobRuntime.class);
        SysScheduledJob executing = new SysScheduledJob().setId(2L);
        SysScheduledJob other = new SysScheduledJob().setId(3L);
        when(jobs.listAll()).thenReturn(List.of(executing, other));
        when(client.getScheduledExecutionsForTask(SchedulerConfig.ADMIN_JOB_TASK_NAME)).thenReturn(List.of());
        doThrow(mock(TaskInstanceCurrentlyExecutingException.class)).when(runtime).syncSchedule(executing);

        assertDoesNotThrow(() -> new SchedulerStartupSync(jobs, client, runtime).syncAll());

        verify(runtime).syncSchedule(executing);
        verify(runtime).syncSchedule(other);
    }

    @Test
    void unrelatedStartupErrorsStillPropagate() {
        SysScheduledJobService jobs = mock(SysScheduledJobService.class);
        SchedulerClient client = mock(SchedulerClient.class);
        SchedulerJobRuntime runtime = mock(SchedulerJobRuntime.class);
        SysScheduledJob job = new SysScheduledJob().setId(2L);
        when(jobs.listAll()).thenReturn(List.of(job));
        IllegalStateException failure = new IllegalStateException("database failure");
        doThrow(failure).when(runtime).syncSchedule(job);

        assertSame(failure, assertThrows(IllegalStateException.class,
                () -> new SchedulerStartupSync(jobs, client, runtime).syncAll()));
    }

    @Test
    @SuppressWarnings("unchecked")
    void orphanCancellationErrorsStillPropagate() {
        SysScheduledJobService jobs = mock(SysScheduledJobService.class);
        SchedulerClient client = mock(SchedulerClient.class);
        SchedulerJobRuntime runtime = mock(SchedulerJobRuntime.class);
        when(jobs.listAll()).thenReturn(List.of());
        TaskInstance<Object> executing = mock(TaskInstance.class);
        TaskInstance<Object> other = mock(TaskInstance.class);
        when(executing.getId()).thenReturn("job-2");
        when(other.getId()).thenReturn("job-3");
        ScheduledExecution<Object> first = mock(ScheduledExecution.class);
        ScheduledExecution<Object> second = mock(ScheduledExecution.class);
        when(first.getTaskInstance()).thenReturn(executing);
        when(second.getTaskInstance()).thenReturn(other);
        when(client.getScheduledExecutionsForTask(SchedulerConfig.ADMIN_JOB_TASK_NAME)).thenReturn(List.of(first, second));
        TaskInstanceCurrentlyExecutingException failure = mock(TaskInstanceCurrentlyExecutingException.class);
        doThrow(failure).when(client).cancel(executing);

        assertSame(failure, assertThrows(TaskInstanceCurrentlyExecutingException.class,
                () -> new SchedulerStartupSync(jobs, client, runtime).syncAll()));

        verify(client).cancel(executing);
        org.mockito.Mockito.verify(client, org.mockito.Mockito.never()).cancel(other);
    }
}
