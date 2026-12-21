package com.lesofn.archforge.server.web.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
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
import com.lesofn.archforge.cms.api.service.CmsArticleService;
import com.lesofn.archforge.cms.api.service.CmsCategoryService;
import com.lesofn.archforge.cms.testing.ArticleTestBuilder;
import com.lesofn.archforge.infrastructure.auth.LoginContext;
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
        when(articleService.pagePublished(any(), isNull(), isNull()))
                .thenReturn(new PageImpl<>(List.of(article)));
        when(categoryService.findById(article.getCategoryId())).thenReturn(Optional.of(category));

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

    /** One query per article for its category and one for its cover made the list slower with every row. */
    @Test
    void aPageLooksUpItsCategoriesAndCoversOnce() throws Exception {
        CmsArticle first = ArticleTestBuilder.anArticle().withSlug("one").published().build();
        CmsArticle second = ArticleTestBuilder.anArticle().withSlug("two").published().build();
        first.setCoverImageFileId(11L);
        second.setCoverImageFileId(12L);
        when(articleService.pagePublished(any(), isNull(), isNull())).thenReturn(new PageImpl<>(List.of(first, second)));
        when(categoryService.findById(first.getCategoryId()))
                .thenReturn(Optional.of(new CmsCategory().setName("技术").setSlug("tech")));
        when(sysFileService.existingIds(Set.of(11L, 12L))).thenReturn(Set.of(11L));

        mockMvc.perform(get("/web/articles"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.list[0].coverImageUrl").value(org.hamcrest.Matchers.endsWith("/web/file/11")))
                .andExpect(jsonPath("$.list[1].coverImageUrl").value(""))
                .andExpect(jsonPath("$.list[1].categoryName").value("技术"));

        verify(categoryService, times(1)).findById(first.getCategoryId());
        verify(sysFileService, never()).findById(any());
    }

    @Test
    void articleDetailResolvesCategory() throws Exception {
        CmsArticle article = ArticleTestBuilder.anArticle()
                .withSlug("detail-slug")
                .published()
                .build();
        CmsCategory category = new CmsCategory().setName("随笔").setSlug("essay");
        when(articleService.findPublishedBySlug("detail-slug")).thenReturn(Optional.of(article));
        when(categoryService.findById(article.getCategoryId())).thenReturn(Optional.of(category));

        mockMvc.perform(get("/web/articles/detail-slug"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slug").value("detail-slug"))
                .andExpect(jsonPath("$.title").value(article.getTitle()))
                .andExpect(jsonPath("$.categoryName").value("随笔"));
    }

    @Test
    void createArticleDefaultsToDraftAndReturnsGeneratedId() throws Exception {
        ArgumentCaptor<CmsArticle> captor = ArgumentCaptor.forClass(CmsArticle.class);
        when(articleService.create(captor.capture())).thenAnswer(inv -> {
            CmsArticle a = inv.getArgument(0);
            a.setId(99L);
            return a;
        });

        mockMvc.perform(post("/web/articles")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"categoryId\":1,\"title\":\"Hello\",\"content\":\"<p>x</p>\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").value(99));

        assertEquals(com.lesofn.archforge.cms.api.enums.CmsArticleStatus.DRAFT, captor.getValue().getStatus());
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
        when(categoryService.findById(article.getCategoryId())).thenReturn(Optional.empty());

        mockMvc.perform(get("/web/user/articles"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.list[0].title").value("我的文章"));
    }
}
