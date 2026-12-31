package com.lesofn.archforge.server.web.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lesofn.archforge.cms.api.domain.CmsArticle;
import com.lesofn.archforge.cms.api.domain.CmsCategory;
import com.lesofn.archforge.cms.api.service.CmsArticleService;
import com.lesofn.archforge.cms.internal.dao.CmsArticleRepository;
import com.lesofn.archforge.cms.internal.dao.CmsCategoryRepository;
import com.lesofn.archforge.cms.testing.ArticleTestBuilder;
import com.lesofn.archforge.server.web.AbstractWebIntegrationTest;
import com.lesofn.archforge.user.api.domain.SysUser;
import com.lesofn.archforge.user.api.service.SysUserService;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.client.RestClient;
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
    @Autowired
    private SysUserService users;
    @Autowired
    private PasswordEncoder encoder;

    @Test
    void aPublishedArticleIsServedFromTheCacheUntilAWriteEvictsIt() throws Exception {
        SysUser owner = new SysUser().setUsername("cache." + UUID.randomUUID().toString().substring(0, 8))
                .setNickname("Cache fixture");
        String encodedPassword = encoder.encode(UUID.randomUUID() + "Aa1!");
        owner.prepareForCreate(encodedPassword);
        owner.changePassword(encodedPassword);
        users.create(owner);
        RestClient anonymous = RestClient.builder().baseUrl("http://localhost:" + port)
                .requestFactory(new JdkClientHttpRequestFactory(HttpClient.newBuilder().build())).build();
        int anonymousProfileStatus = anonymous.get().uri("/web/user/profile")
                .exchange((request, response) -> response.getStatusCode().value());
        assertEquals(401, anonymousProfileStatus);
        CmsCategory category = categoryRepository.save(new CmsCategory().setName("缓存测试").setSlug("it-cache-category"));
        CmsArticle article = articleRepository.save(ArticleTestBuilder.anArticle()
                .withAuthorId(owner.getUserId())
                .withCategoryId(category.getId())
                .withSlug("it-cached-article")
                .withTitle("before")
                .published()
                .build());

        assertEquals("before", titleOf(anonymous, "/web/articles/it-cached-article"));

        // changed behind the service's back: nothing evicts, so the next read must still be the cached one
        jdbcTemplate.update("UPDATE cms_article SET title = 'changed in the database' WHERE id = ?", article.getId());
        assertEquals("before", titleOf(anonymous, "/web/articles/it-cached-article"));

        Set<String> keys = Objects.requireNonNull(redis.keys("archforge:cms:article:published::*"));
        assertFalse(keys.isEmpty(), "no L2 entry under the shared prefix; keys: " + redis.keys("*cms*"));

        // a write through the service evicts: the article is offline now, so the detail is gone
        articleService.offline(article.getId());
        assertTrue(articleService.findPublishedBySlug("it-cached-article").isEmpty(),
                "offline article remains in published cache");
        Answer publicRead = anonymous.get().uri("/web/articles/it-cached-article")
                .exchange((request, response) -> new Answer(response.getStatusCode().value(), new String(response.getBody()
                        .readAllBytes(), StandardCharsets.UTF_8)));
        assertEquals(404, publicRead.status(), publicRead.body());
        Answer ownerRead = anonymous.get().uri("/web/articles/it-cached-article")
                .header("x-archforge-userid", String.valueOf(owner.getUserId()))
                .exchange((request, response) -> new Answer(response.getStatusCode().value(), new String(response.getBody()
                        .readAllBytes(), StandardCharsets.UTF_8)));
        assertEquals(200, ownerRead.status(), ownerRead.body());
    }

    @SuppressWarnings("unchecked")
    private String titleOf(RestClient client, String path) throws Exception {
        Map<String, Object> body = OBJECT_MAPPER.readValue(client.get().uri(path).retrieve().body(String.class),
                Map.class);
        return String.valueOf(dataOf(body).get("title"));
    }

    private record Answer(int status, String body) {
    }
}
