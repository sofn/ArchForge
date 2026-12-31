package com.lesofn.archforge.server.admin.service.scheduler;

import com.lesofn.archforge.infrastructure.config.ArchForgeProperties;
import com.lesofn.archforge.user.api.service.SysJobLogService;
import java.time.LocalDateTime;
import java.time.ZoneId;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/** Cluster-coordinated db-scheduler maintenance; it does not create a log entry for its own cleanup. */
@Component
@Slf4j
public class JobLogRetention {
    private final SysJobLogService logs;
    private final int days;

    public JobLogRetention(SysJobLogService logs, ArchForgeProperties properties) {
        this.logs = logs;
        days = properties.getScheduler().getLogRetentionDays();
        if (days < 1) {
            throw new IllegalArgumentException("arch-forge.scheduler.log-retention-days must be positive");
        }
    }

    public long prune() {
        return pruneAt(LocalDateTime.now(ZoneId.systemDefault()));
    }

    long pruneAt(LocalDateTime now) {
        LocalDateTime cutoff = now.minusDays(days);
        long removed = logs.deleteBefore(cutoff);
        log.info("Removed {} scheduler execution logs before {}", removed, cutoff);
        return removed;
    }
}
