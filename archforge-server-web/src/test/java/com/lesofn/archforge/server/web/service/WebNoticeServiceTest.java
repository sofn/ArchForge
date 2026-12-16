package com.lesofn.archforge.server.web.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

import com.lesofn.archforge.server.web.dto.WebNoticeResponse;
import com.lesofn.archforge.server.web.dto.WebOperationLogResponse;
import com.lesofn.archforge.user.api.service.SysNoticeService;
import com.lesofn.archforge.user.api.service.SysOperLogService;
import com.lesofn.archforge.infrastructure.auth.LoginContext;
import com.lesofn.archforge.user.api.domain.SysNotice;
import com.lesofn.archforge.user.api.domain.SysOperLog;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class WebNoticeServiceTest {

    @Mock
    private SysNoticeService noticeService;

    @Mock
    private SysOperLogService operLogService;

    @InjectMocks
    private WebNoticeService service;

    @Test
    void latestNoticesMapsEntityFields() {
        SysNotice notice = new SysNotice();
        notice.setNoticeId(1L);
        notice.setNoticeTitle("系统维护");
        notice.setNoticeContent("今晚升级");
        notice.setNoticeType(2);
        notice.setCreateTime(LocalDateTime.of(2026, 9, 12, 10, 0));
        when(noticeService.latestPublished(20)).thenReturn(List.of(notice));

        List<WebNoticeResponse> notices = service.latestNotices();

        assertEquals(1, notices.size());
        assertEquals(1L, notices.get(0).getId());
        assertEquals("系统维护", notices.get(0).getTitle());
        assertEquals("今晚升级", notices.get(0).getContent());
        assertEquals(2, notices.get(0).getNoticeType());
    }

    /** The operation log is the back office's audit trail: a C-end user sees their own entries, nobody else's. */
    @Test
    void latestOperationLogsOnlyShowsTheCallersOwnEntries() {
        SysOperLog adminLog = new SysOperLog();
        adminLog.setOperId(1L);
        adminLog.setUsername("admin");
        SysOperLog ownLog = new SysOperLog();
        ownLog.setOperId(2L);
        ownLog.setUsername("alice");
        when(operLogService.latest(20)).thenReturn(List.of(adminLog, ownLog));

        LoginContext.setWebUser(3L, "alice");
        try {
            List<WebOperationLogResponse> logs = service.latestOperationLogs();

            assertEquals(1, logs.size());
            assertEquals(2L, logs.get(0).getId());
        } finally {
            LoginContext.clearWebUser();
        }
    }

    @Test
    void latestOperationLogsMapsEntityFields() {
        SysOperLog log = new SysOperLog();
        log.setOperId(9L);
        log.setUsername("alice");
        log.setModule("文章");
        log.setSummary("发布文章");
        log.setOperatingTime(LocalDateTime.of(2026, 9, 12, 11, 0));
        when(operLogService.latest(20)).thenReturn(List.of(log));

        LoginContext.setWebUser(3L, "alice");
        List<WebOperationLogResponse> logs;
        try {
            logs = service.latestOperationLogs();
        } finally {
            LoginContext.clearWebUser();
        }

        assertEquals(1, logs.size());
        assertEquals(9L, logs.get(0).getId());
        assertEquals("alice", logs.get(0).getUsername());
        assertEquals("发布文章", logs.get(0).getSummary());
    }
}
