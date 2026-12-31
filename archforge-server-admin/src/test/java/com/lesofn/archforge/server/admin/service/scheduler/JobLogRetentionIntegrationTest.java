package com.lesofn.archforge.server.admin.service.scheduler;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.lesofn.archforge.common.persistence.testsupport.AbstractIntegrationTest;
import com.lesofn.archforge.server.admin.Application;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest(classes = Application.class, properties = "arch-forge.scheduler.enabled=false")
class JobLogRetentionIntegrationTest extends AbstractIntegrationTest {
    @Autowired
    private JobLogRetention retention;
    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void deletesSuccessAndFailureStrictlyBeforeTheRetentionBoundary() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 31, 0, 0);
        LocalDateTime cutoff = now.minusDays(30);
        jdbc.update("INSERT INTO sys_job_log(job_name,status,started_at) VALUES (?,?,?),(?,?,?),(?,?,?),(?,?,?)",
                "retention-fixture", 0, cutoff.minusSeconds(1), "retention-fixture", 1, cutoff.minusSeconds(1),
                "retention-fixture", 0, cutoff, "retention-fixture", 1, cutoff.plusSeconds(1));
        try {
            assertEquals(2, retention.pruneAt(now));
            assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM sys_job_log WHERE job_name='retention-fixture'",
                    Integer.class));
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM sys_job_log WHERE job_name='retention-fixture' " +
                    "AND started_at < ?", Integer.class, cutoff));
        } finally {
            jdbc.update("DELETE FROM sys_job_log WHERE job_name='retention-fixture'");
        }
    }
}
