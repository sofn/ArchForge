package com.lesofn.archforge.server.web.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.lesofn.archforge.cms.api.domain.CmsArticle;
import com.lesofn.archforge.cms.api.domain.CmsCategory;
import com.lesofn.archforge.cms.api.enums.CmsArticleStatus;
import com.lesofn.archforge.cms.api.service.CmsArticleService;
import com.lesofn.archforge.cms.api.service.CmsCategoryService;
import com.lesofn.archforge.cms.testing.ArticleTestBuilder;
import com.lesofn.archforge.infrastructure.auth.LoginContext;
import com.lesofn.archforge.user.api.domain.SysFile;
import com.lesofn.archforge.user.api.service.SysFileService;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class WebCmsControllerTest {

    @Mock
    private CmsCategoryService categoryService;

    @Mock
    private CmsArticleService articleService;

    @Mock
    private SysFileService sysFileService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        WebCmsController controller = new WebCmsController(categoryService, articleService, sysFileService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
        LoginContext.setWebUser(7L, "alice");
    }

    @AfterEach
    void tearDown() {
        LoginContext.clearWebUser();
    }

    @Test
    void categoriesIncludePublishedArticleCount() throws Exception {
        CmsCategory category = new CmsCategory().setName("技术").setSlug("tech");
        category.setId(1L);
        when(categoryService.listVisible()).thenReturn(List.of(category));
        when(articleService.countPublishedByCategory()).thenReturn(Map.of(1L, 3L));

        mockMvc.perform(get("/web/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("技术"))
                .andExpect(jsonPath("$[0].slug").value("tech"))
                .andExpect(jsonPath("$[0].articleCount").value(3));
    }

    @Test
    void articlesReturnsPagedSummaries() throws Exception {
        CmsArticle article = ArticleTestBuilder.anArticle()
                .withSlug("hello-world")
                .published()
                .build();
        CmsCategory category = new CmsCategory().setName("技术").setSlug("tech");
        category.setId(article.getCategoryId());
        when(articleService.pagePublished(any(), isNull(), isNull()))
                .thenReturn(new PageImpl<>(List.of(article)));
        when(categoryService.findAllByIds(anyCollection())).thenReturn(Map.of(article.getCategoryId(), category));

        mockMvc.perform(get("/web/articles"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.currentPage").value(1))
                .andExpect(jsonPath("$.list[0].slug").value("hello-world"))
                .andExpect(jsonPath("$.list[0].categoryName").value("技术"));
    }

    /** The list is public: without a cap one request reads the whole table. */
    @Test
    void pageSizeIsCapped() throws Exception {
        when(articleService.pagePublished(any(), isNull(), isNull())).thenReturn(new PageImpl<>(List.of()));
        when(articleService.pageByAuthorId(any(), eq(7L))).thenReturn(new PageImpl<>(List.of()));

        mockMvc.perform(get("/web/articles").param("pageSize", "100000")).andExpect(status().isOk());
        mockMvc.perform(get("/web/user/articles").param("pageSize", "100000")).andExpect(status().isOk());

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(articleService).pagePublished(pageable.capture(), isNull(), isNull());
        verify(articleService).pageByAuthorId(pageable.capture(), eq(7L));
        pageable.getAllValues().forEach(p -> assertEquals(100, p.getPageSize()));
    }

    /** Batch lookups for categories and publicly visible covers — never leaks private files. */
    @Test
    void aPageLooksUpItsCategoriesAndPublicCoversOnce() throws Exception {
        CmsArticle first = ArticleTestBuilder.anArticle().withSlug("one").published().build();
        CmsArticle second = ArticleTestBuilder.anArticle().withSlug("two").published().build();
        first.setCoverImageFileId(11L);
        second.setCoverImageFileId(12L);
        CmsCategory tech = new CmsCategory().setName("技术").setSlug("tech");
        tech.setId(first.getCategoryId());
        when(articleService.pagePublished(any(), isNull(), isNull())).thenReturn(new PageImpl<>(List.of(first, second)));
        when(categoryService.findAllByIds(Set.of(first.getCategoryId())))
                .thenReturn(Map.of(first.getCategoryId(), tech));
        when(sysFileService.existingPublicIds(Set.of(11L, 12L))).thenReturn(Set.of(11L));

        mockMvc.perform(get("/web/articles"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.list[0].coverImageUrl").value(org.hamcrest.Matchers.endsWith("/web/file/11")))
                .andExpect(jsonPath("$.list[1].coverImageUrl").value(""))
                .andExpect(jsonPath("$.list[1].categoryName").value("技术"));

        verify(categoryService, times(1)).findAllByIds(Set.of(first.getCategoryId()));
        verify(sysFileService, never()).findById(any());
    }

    @Test
    void articleDetailResolvesCategoryAndHidesPrivateCover() throws Exception {
        CmsArticle article = ArticleTestBuilder.anArticle()
                .withSlug("detail-slug")
                .published()
                .build();
        article.setCoverImageFileId(55L);
        SysFile privateFile = new SysFile().setFileId(55L).setPublicVisible(false);
        CmsCategory category = new CmsCategory().setName("随笔").setSlug("essay");
        when(articleService.findPublishedBySlug("detail-slug")).thenReturn(Optional.of(article));
        when(categoryService.findById(article.getCategoryId())).thenReturn(Optional.of(category));
        when(sysFileService.findById(55L)).thenReturn(Optional.of(privateFile));

        mockMvc.perform(get("/web/articles/detail-slug"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slug").value("detail-slug"))
                .andExpect(jsonPath("$.title").value(article.getTitle()))
                .andExpect(jsonPath("$.categoryName").value("随笔"))
                .andExpect(jsonPath("$.coverImageUrl").value(""));
    }

    @Test
    void createArticleDefaultsToDraftValidatesVisibleCategoryAndTruncatesLongSlug() throws Exception {
        CmsCategory visible = new CmsCategory().setName("技术").setSlug("tech").setStatus(1);
        visible.setId(1L);
        when(categoryService.findById(1L)).thenReturn(Optional.of(visible));
        ArgumentCaptor<CmsArticle> captor = ArgumentCaptor.forClass(CmsArticle.class);
        when(articleService.create(captor.capture())).thenAnswer(inv -> {
            CmsArticle a = inv.getArgument(0);
            a.setId(99L);
            return a;
        });

        String longTitle = "a".repeat(250);
        mockMvc.perform(post("/web/articles")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"categoryId\":1,\"title\":\"" + longTitle + "\",\"content\":\"<p>x</p>\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").value(99));

        assertEquals(CmsArticleStatus.DRAFT, captor.getValue().getStatus());
        assertTrue(captor.getValue().getSlug().length() <= 256);
    }

    @Test
    void createArticleRejectsHiddenCategoryAndPrivateUnownedCover() throws Exception {
        CmsCategory hidden = new CmsCategory().setName("Hidden").setSlug("hidden").setStatus(0);
        hidden.setId(2L);
        when(categoryService.findById(2L)).thenReturn(Optional.of(hidden));

        mockMvc.perform(post("/web/articles")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"categoryId\":2,\"title\":\"Hello\",\"content\":\"body\"}"))
                .andExpect(status().isBadRequest());

        CmsCategory visible = new CmsCategory().setName("Tech").setSlug("tech").setStatus(1);
        visible.setId(1L);
        when(categoryService.findById(1L)).thenReturn(Optional.of(visible));
        SysFile otherPrivate = new SysFile().setFileId(77L).setPublicVisible(false).setContentType("image/png");
        otherPrivate.setCreatorId(999L);
        when(sysFileService.findById(77L)).thenReturn(Optional.of(otherPrivate));

        mockMvc.perform(post("/web/articles")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"categoryId\":1,\"title\":\"Hello\",\"content\":\"body\",\"coverImageFileId\":77}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void buildUniqueSlugNeverExceedsColumnLimitAndAvoidsReservedMe() {
        String longSlug = WebCmsController.buildUniqueSlug("x".repeat(256));
        assertTrue(longSlug.length() <= 210);
        String meSlug = WebCmsController.buildUniqueSlug("me");
        assertFalse("me".equals(meSlug));
        assertTrue(meSlug.startsWith("article-"));
        String trimmed = WebCmsController.buildUniqueSlug("---Hello   World---");
        assertTrue(trimmed.startsWith("hello-world-"), trimmed);
    }

    @Test
    void authorCanPreviewOwnDraftWhileOthersReceive404() throws Exception {
        CmsArticle draft = ArticleTestBuilder.anArticle()
                .withSlug("my-draft")
                .withAuthorId(7L)
                .build();
        when(articleService.findPublishedBySlug("my-draft")).thenReturn(Optional.empty());
        when(articleService.findBySlug("my-draft")).thenReturn(Optional.of(draft));
        when(categoryService.findById(draft.getCategoryId())).thenReturn(Optional.empty());

        // Logged in as author 7 -> allowed
        mockMvc.perform(get("/web/articles/my-draft"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slug").value("my-draft"));

        // Different user -> 404
        LoginContext.setWebUser(8L, "bob");
        mockMvc.perform(get("/web/articles/my-draft"))
                .andExpect(status().isNotFound());

        // Anonymous -> 404
        LoginContext.clearWebUser();
        mockMvc.perform(get("/web/articles/my-draft"))
                .andExpect(status().isNotFound());
    }

    @Test
    void myArticlesScopesToCurrentUser() throws Exception {
        CmsArticle article = ArticleTestBuilder.anArticle()
                .withAuthorId(7L)
                .withTitle("我的文章")
                .build();
        when(articleService.pageByAuthorId(any(), eq(7L))).thenReturn(new PageImpl<>(List.of(article)));
        when(categoryService.findAllByIds(anyCollection())).thenReturn(Map.of());

        mockMvc.perform(get("/web/user/articles"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.list[0].title").value("我的文章"));
    }
}
