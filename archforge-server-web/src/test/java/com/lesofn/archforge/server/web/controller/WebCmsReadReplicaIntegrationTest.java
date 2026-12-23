package com.lesofn.archforge.server.web.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

import com.baomidou.dynamic.datasource.toolkit.DynamicDataSourceContextHolder;
import com.lesofn.archforge.cms.api.service.CmsArticleService;
import com.lesofn.archforge.cms.api.service.CmsCategoryService;
import com.lesofn.archforge.server.web.AbstractWebIntegrationTest;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.invocation.InvocationOnMock;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.AopTestUtils;

/**
 * The public list endpoints read from the replica; what an author must read back at once (a detail with its
 * version) stays on the primary. {@code @DS} on the controller method brackets the whole call, so the test records
 * the routing key in force while the service method runs.
 */
@Tag("slow")
class WebCmsReadReplicaIntegrationTest extends AbstractWebIntegrationTest {

    @MockitoSpyBean
    private CmsArticleService articleService;

    @MockitoSpyBean
    private CmsCategoryService categoryService;

    private final List<String> routedTo = new CopyOnWriteArrayList<>();

    @BeforeEach
    void recordTheRoutingKeyOfEveryRead() {
        // the spies sit inside the cache and transaction proxies: stub the spy itself, not the proxy around it
        CmsArticleService articles = AopTestUtils.getUltimateTargetObject(articleService);
        CmsCategoryService categories = AopTestUtils.getUltimateTargetObject(categoryService);
        doAnswer(this::record).when(articles).pagePublished(any(), any(), any());
        doAnswer(this::record).when(articles).findPublishedBySlug(any());
        doAnswer(this::record).when(categories).listVisible();
    }

    @Test
    void theArticleListAndTheCategoriesReadFromTheReplica() {
        restClient().get().uri("/web/articles").retrieve().toBodilessEntity();
        restClient().get().uri("/web/categories").retrieve().toBodilessEntity();

        assertEquals(List.of("slave", "slave"), routedTo);
    }

    @Test
    void theArticleDetailStaysOnThePrimary() {
        restClient().get().uri("/web/articles/no-such-article").exchange((request, response) -> response.getStatusCode());

        assertEquals(List.of("primary"), routedTo);
    }

    private Object record(InvocationOnMock call) throws Throwable {
        String key = DynamicDataSourceContextHolder.peek();
        routedTo.add(key == null ? "primary" : key);
        return call.callRealMethod();
    }
}
