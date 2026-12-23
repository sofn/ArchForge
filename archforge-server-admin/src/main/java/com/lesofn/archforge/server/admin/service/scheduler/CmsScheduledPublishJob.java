package com.lesofn.archforge.server.admin.service.scheduler;

import com.lesofn.archforge.cms.api.service.CmsArticleService;
import java.time.LocalDateTime;
import java.time.ZoneId;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Scheduler target for the seeded job {@code cms-publish-due}: every minute, publish the drafts whose scheduled
 * time has come. A bean of its own, so allow-listing it lets a job call this one method and nothing else of the
 * article service. db-scheduler runs each trigger on one node only, so no lock is needed here.
 */
@Slf4j
@Component("cmsScheduledPublishJob")
@RequiredArgsConstructor
public class CmsScheduledPublishJob {

    private final CmsArticleService articleService;

    public void publishDue() {
        int published = articleService.publishDue(LocalDateTime.now(ZoneId.systemDefault()));
        if (published > 0) {
            log.info("[cms] published {} scheduled article(s)", published);
        }
    }
}
