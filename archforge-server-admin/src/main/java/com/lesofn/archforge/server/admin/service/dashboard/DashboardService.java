package com.lesofn.archforge.server.admin.service.dashboard;

import com.lesofn.archforge.cms.api.enums.CmsArticleStatus;
import com.lesofn.archforge.cms.api.service.CmsArticleService;
import com.lesofn.archforge.meta.table.api.service.MetaDefinitionRegistry;
import com.lesofn.archforge.task.api.service.TaskStats;
import com.lesofn.archforge.user.api.service.SysUserService;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class DashboardService {

    private static final int DEFAULT_TREND_DAYS = 7;
    private static final int MAX_TREND_DAYS = 31;

    private final SysUserService userService;
    private final CmsArticleService articleService;
    private final MetaDefinitionRegistry metaDefinitionRegistry;
    private final TaskStats taskStats;
    private final ReviewPermissionChecker reviewPermissionChecker;

    public DashboardMetricsResponse metrics() {
        return new DashboardMetricsResponse(userService.countNotDeleted(), articleService
                .countNotDeleted(), metaDefinitionRegistry.count(), taskStats.countNotDeleted());
    }

    /** Totals as they stood at the end of each of the last {@code days} days: 7 by default, 31 at most. */
    public List<DashboardTrendPoint> trends(int days) {
        int window = days > 0 ? Math.min(days, MAX_TREND_DAYS) : DEFAULT_TREND_DAYS;
        LocalDate today = LocalDate.now(ZoneId.systemDefault());
        List<DashboardTrendPoint> points = new ArrayList<>();
        for (int i = window - 1; i >= 0; i--) {
            LocalDate date = today.minusDays(i);
            LocalDateTime endOfDay = date.plusDays(1).atStartOfDay();
            // shortcut: two counts per day, bounded by MAX_TREND_DAYS; group by day in SQL if this page gets slow
            points.add(new DashboardTrendPoint(date.toString(), userService.countCreatedBefore(endOfDay), articleService
                    .countCreatedBefore(endOfDay)));
        }
        return points;
    }

    public List<DashboardActivity> recentActivities() {
        return articleService
                .latest(8)
                .stream()
                .map(article -> new DashboardActivity("article", article.getTitle() != null ? article.getTitle()
                        : "article-" + article.getId(), article.getUpdateTime() != null ? article.getUpdateTime().toString()
                                : ""))
                .toList();
    }

    /** What is waiting for this user: drafts to review, and their own unfinished tasks. */
    public List<DashboardTodo> todo(long currentUid) {
        List<DashboardTodo> todos = new ArrayList<>();
        if (reviewPermissionChecker.canReviewArticles()) {
            todos.add(new DashboardTodo("待审核文章", articleService.countByStatus(CmsArticleStatus.DRAFT), "/cms/article/index"));
        }
        todos.add(new DashboardTodo("我未完成的任务", taskStats.countOpenOwnedBy(currentUid), "/example/task/index"));
        return todos;
    }
}
