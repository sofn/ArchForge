package com.lesofn.archforge.server.admin.service.scheduler;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import com.github.kagkarlsson.scheduler.SchedulerClient;
import com.github.kagkarlsson.scheduler.exceptions.TaskInstanceNotFoundException;
import com.github.kagkarlsson.scheduler.task.TaskInstanceId;
import com.lesofn.archforge.user.api.domain.SysScheduledJob;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.junit.jupiter.api.Test;

class DbSchedulerJobRuntimeTest {

    /**
     * A paused job has no scheduled instance. The start-up sync cancels every paused job, so each one logged a WARN
     * with a stack on every start.
     */
    @Test
    void cancellingAJobThatIsNotScheduledIsNotAWarning() {
        SchedulerClient client = mock(SchedulerClient.class);
        doThrow(new TaskInstanceNotFoundException("admin-scheduler-job", "job-1")).when(client).cancel(any(
                TaskInstanceId.class));
        List<LogEvent> events = new CopyOnWriteArrayList<>();
        AbstractAppender capture = new AbstractAppender("capture", null, null, true, Property.EMPTY_ARRAY) {
            @Override
            public void append(LogEvent event) {
                events.add(event.toImmutable());
            }
        };
        capture.start();
        Logger logger = (Logger) LogManager.getLogger(DbSchedulerJobRuntime.class);
        logger.addAppender(capture);
        // after addAppender (it resets the level): without a log4j2 configuration the root level is ERROR
        logger.setLevel(Level.ALL);
        try {
            new DbSchedulerJobRuntime(client).cancelSchedule(new SysScheduledJob().setId(1L));
        } finally {
            logger.removeAppender(capture);
            logger.setLevel(null);
        }

        assertTrue(events.stream().noneMatch(e -> e.getLevel().isMoreSpecificThan(Level.WARN)), events.toString());
    }
}
