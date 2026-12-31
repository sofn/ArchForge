package com.lesofn.archforge.server.admin.service.scheduler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.lesofn.archforge.infrastructure.config.ArchForgeProperties;
import com.lesofn.archforge.user.api.service.SysJobLogService;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class JobLogRetentionTest {
    @Mock
    private SysJobLogService logs;

    @Test
    void retainsThirtyDaysByDefault() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 31, 3, 0);
        when(logs.deleteBefore(now.minusDays(30))).thenReturn(2L);
        assertEquals(2, new JobLogRetention(logs, new ArchForgeProperties()).pruneAt(now));
        verify(logs).deleteBefore(now.minusDays(30));
    }

    @Test
    void refusesNonPositiveRetentionBeforeAnythingCanBeDeleted() {
        ArchForgeProperties properties = new ArchForgeProperties();
        properties.getScheduler().setLogRetentionDays(0);
        assertThrows(IllegalArgumentException.class, () -> new JobLogRetention(logs, properties));
    }
}
