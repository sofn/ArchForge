package com.lesofn.archforge.server.admin.service.scheduler;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.github.kagkarlsson.scheduler.task.schedule.Schedules;
import com.lesofn.archforge.user.api.domain.SysJobLog;
import com.lesofn.archforge.user.api.service.SysJobLogService;
import com.lesofn.archforge.user.api.service.SysScheduledJobService;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;

class ReflectionJobHandlerTest {

    private final SysJobLogService jobLogService = mock(SysJobLogService.class);
    private final SysScheduledJobService jobService = mock(SysScheduledJobService.class);
    private final ApplicationContext context = mock(ApplicationContext.class);

    /**
     * A row in scheduled_tasks is data: it can predate a tightened allow-list or be written past the admin API. The
     * list is checked again when the job runs.
     */
    @Test
    void aBeanOffTheAllowListIsNotCalledWhenTheJobRuns() {
        when(jobService.isAllowedJobBean("dataSource")).thenReturn(false);

        new ReflectionJobHandler(jobLogService, jobService, context).run(
                new JobInvocationData(1L, "job", "DEFAULT", "dataSource", "getConnection", null, Schedules.cron(
                        "0 0 0 * * *")));

        verify(context, never()).getBean(anyString());
        verify(jobLogService).record(any(SysJobLog.class));
    }
}
