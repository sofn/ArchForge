package com.lesofn.archforge.server.admin.service.dashboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.lesofn.archforge.cms.api.enums.CmsArticleStatus;
import com.lesofn.archforge.cms.api.service.CmsArticleService;
import com.lesofn.archforge.cms.api.domain.CmsArticle;
import com.lesofn.archforge.cms.testing.ArticleTestBuilder;
import com.lesofn.archforge.meta.table.api.service.MetaDefinitionRegistry;
import com.lesofn.archforge.task.api.service.TaskStats;
import com.lesofn.archforge.user.api.service.SysUserService;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Unit tests for {@link DashboardService}. */
@Tag("P1")
@ExtendWith(MockitoExtension.class)
class DashboardServiceTest {

    @Mock
    private SysUserService userService;
    @Mock
    private CmsArticleService articleService;
    @Mock
    private MetaDefinitionRegistry metaDefinitionRegistry;

    @Mock
    private TaskStats taskStats;
    @Mock
    private ReviewPermissionChecker reviewPermissionChecker;

    @InjectMocks
    private DashboardService service;

    @Test
    void metricsCountsLiveRowsOnly() {
        when(userService.countNotDeleted()).thenReturn(11L);
        when(articleService.countNotDeleted()).thenReturn(22L);
        when(metaDefinitionRegistry.count()).thenReturn(33L);
        when(taskStats.countNotDeleted()).thenReturn(44L);

        DashboardMetricsResponse metrics = service.metrics();

        assertEquals(11L, metrics.userCount());
        assertEquals(22L, metrics.articleCount());
        assertEquals(33L, metrics.metaTableCount());
        assertEquals(44L, metrics.taskCount());
    }

    @Test
    void trendsDefaultToSevenDaysAndReportTheTotalAtTheEndOfEachDay() {
        LocalDate today = LocalDate.now(ZoneId.systemDefault());
        LocalDateTime endOfToday = today.plusDays(1).atStartOfDay();
        when(userService.countCreatedBefore(any())).thenAnswer(call -> endOfToday.equals(call.getArgument(0)) ? 5L : 3L);
        when(articleService.countCreatedBefore(any())).thenAnswer(call -> endOfToday.equals(call.getArgument(0)) ? 6L
                : 0L);

        List<DashboardTrendPoint> points = service.trends(0);

        assertEquals(7, points.size());
        assertEquals(new DashboardTrendPoint(today.minusDays(1).toString(), 3L, 0L), points.get(5));
        assertEquals(new DashboardTrendPoint(today.toString(), 5L, 6L), points.get(6));
    }

    @Test
    void trendsHonorAPositiveWindowUpToAMonth() {
        assertEquals(3, service.trends(3).size());
        assertEquals(31, service.trends(100_000).size());
    }

    @Test
    void recentActivitiesFallsBackToIdWhenTitleMissing() {
        CmsArticle titled = ArticleTestBuilder.anArticle().withId(1L).withTitle("Hello").build();
        // Builders default the title; clear it to exercise the service fallback.
        CmsArticle untitled = ArticleTestBuilder.anArticle().withId(2L).build();
        untitled.setTitle(null);
        when(articleService.latest(8)).thenReturn(List.of(titled, untitled));

        List<DashboardActivity> activities = service.recentActivities();

        assertEquals(2, activities.size());
        assertEquals("article", activities.get(0).type());
        assertEquals("Hello", activities.get(0).title());
        assertEquals("article-2", activities.get(1).title());
    }

    @Test
    void todoIsWhatWaitsForThisUser() {
        when(reviewPermissionChecker.canReviewArticles()).thenReturn(true);
        when(articleService.countByStatus(CmsArticleStatus.DRAFT)).thenReturn(2L);
        when(taskStats.countOpenOwnedBy(9L)).thenReturn(4L);

        List<DashboardTodo> todos = service.todo(9L);

        assertEquals(List.of(new DashboardTodo("待审核文章", 2L, "/cms/article/index"),
                new DashboardTodo("我未完成的任务", 4L, "/example/task/index")), todos);
    }

    @Test
    void todoHidesTheReviewItemWithoutPublishPermission() {
        when(reviewPermissionChecker.canReviewArticles()).thenReturn(false);
        when(taskStats.countOpenOwnedBy(9L)).thenReturn(4L);

        assertEquals(List.of(new DashboardTodo("我未完成的任务", 4L, "/example/task/index")), service.todo(9L));
    }
}
