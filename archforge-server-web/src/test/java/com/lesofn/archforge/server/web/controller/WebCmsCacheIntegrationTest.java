package com.lesofn.archforge.server.web.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.lesofn.archforge.cms.api.domain.CmsArticle;
import com.lesofn.archforge.cms.api.domain.CmsCategory;
import com.lesofn.archforge.cms.api.service.CmsArticleService;
import com.lesofn.archforge.cms.internal.dao.CmsArticleRepository;
import com.lesofn.archforge.cms.internal.dao.CmsCategoryRepository;
import com.lesofn.archforge.cms.testing.ArticleTestBuilder;
import com.lesofn.archforge.server.web.AbstractWebIntegrationTest;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.ObjectMapper;

/**
 * The C-end reads a published article through the two-level cache, and a write through the article service evicts
 * it. The key prefix must be the one both servers share ("archforge"), or the admin server's eviction would never
 * reach this server.
 */
@Tag("slow")
class WebCmsCacheIntegrationTest extends AbstractWebIntegrationTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Autowired
    private CmsArticleRepository articleRepository;

    @Autowired
    private CmsCategoryRepository categoryRepository;

    @Autowired
    private CmsArticleService articleService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private StringRedisTemplate redis;

    @Test
    void aPublishedArticleIsServedFromTheCacheUntilAWriteEvictsIt() throws Exception {
        CmsCategory category = categoryRepository.save(new CmsCategory().setName("缓存测试").setSlug("it-cache-category"));
        CmsArticle article = articleRepository.save(ArticleTestBuilder.anArticle()
                .withCategoryId(category.getId())
                .withSlug("it-cached-article")
                .withTitle("before")
                .published()
                .build());

        assertEquals("before", titleOf("/web/articles/it-cached-article"));

        // changed behind the service's back: nothing evicts, so the next read must still be the cached one
        jdbcTemplate.update("UPDATE cms_article SET title = 'changed in the database' WHERE id = ?", article.getId());
        assertEquals("before", titleOf("/web/articles/it-cached-article"));

        Set<String> keys = Objects.requireNonNull(redis.keys("archforge:cms:article:published::*"));
        assertFalse(keys.isEmpty(), "no L2 entry under the shared prefix; keys: " + redis.keys("*cms*"));

        // a write through the service evicts: the article is offline now, so the detail is gone
        articleService.offline(article.getId());
        int status = restClient().get().uri("/web/articles/it-cached-article")
                .exchange((request, response) -> response.getStatusCode().value());
        assertEquals(404, status);
    }

    @SuppressWarnings("unchecked")
    private String titleOf(String path) throws Exception {
        Map<String, Object> body = OBJECT_MAPPER.readValue(restClient().get().uri(path).retrieve().body(String.class),
                Map.class);
        return String.valueOf(dataOf(body).get("title"));
    }
}
