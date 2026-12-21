package com.lesofn.archforge.server.admin.controller.cms;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.lesofn.archforge.cms.api.domain.CmsArticle;
import com.lesofn.archforge.cms.api.domain.CmsCategory;
import com.lesofn.archforge.cms.api.enums.CmsArticleStatus;
import com.lesofn.archforge.cms.api.service.CmsArticleService;
import com.lesofn.archforge.cms.api.service.CmsCategoryService;
import com.lesofn.archforge.common.auth.SystemLoginUser;
import com.lesofn.archforge.infrastructure.auth.LoginContext;
import com.lesofn.archforge.infrastructure.config.ArchForgeProperties;
import com.lesofn.archforge.infrastructure.file.FileStorageService;
import com.lesofn.archforge.server.admin.convertor.AdminCmsConvertor;
import com.lesofn.archforge.server.admin.dto.AdminPageResponse;
import com.lesofn.archforge.server.admin.dto.request.AdminCmsArticleCreateRequest;
import com.lesofn.archforge.server.admin.dto.request.AdminCmsArticleListRequest;
import com.lesofn.archforge.server.admin.dto.request.AdminCmsCategoryListRequest;
import com.lesofn.archforge.server.admin.dto.response.AdminCmsArticleResponse;
import com.lesofn.archforge.server.admin.dto.response.AdminCmsCategoryResponse;
import com.lesofn.archforge.user.api.domain.SysFile;
import com.lesofn.archforge.user.api.service.SysFileService;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

class CmsControllersSecurityTest {

    @Test
    void articleListClampsPaginationAndBatchLoadsCategoriesWithoutNPlusOne() {
        CmsArticleService articleService = mock(CmsArticleService.class);
        CmsCategoryService categoryService = mock(CmsCategoryService.class);
        AdminCmsConvertor convertor = mock(AdminCmsConvertor.class);
        CmsArticleController controller = new CmsArticleController(articleService, categoryService, convertor);

        CmsArticle a1 = new CmsArticle().setId(1L).setCategoryId(10L).setTitle("t1").setSlug("s1")
                .setStatus(CmsArticleStatus.DRAFT);
        CmsArticle a2 = new CmsArticle().setId(2L).setCategoryId(10L).setTitle("t2").setSlug("s2")
                .setStatus(CmsArticleStatus.PUBLISHED);
        CmsCategory cat = new CmsCategory().setName("Tech").setSlug("tech");
        cat.setId(10L);

        when(articleService.pageAll(any(), isNull(), isNull(), isNull()))
                .thenReturn(new PageImpl<>(List.of(a1, a2)));
        when(categoryService.findAllByIds(anyCollection())).thenReturn(Map.of(10L, cat));
        when(convertor.toArticleResponse(any())).thenAnswer(inv -> new AdminCmsArticleResponse());

        AdminCmsArticleListRequest req = com.lesofn.archforge.common.utils.jackson.JsonUtil.from(
                "{\"currentPage\":null,\"pageSize\":999999}", AdminCmsArticleListRequest.class);

        AdminPageResponse<AdminCmsArticleResponse> resp = controller.list(Objects.requireNonNull(req));

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(articleService).pageAll(pageableCaptor.capture(), isNull(), isNull(), isNull());
        assertEquals(100, pageableCaptor.getValue().getPageSize());
        assertEquals(0, pageableCaptor.getValue().getPageNumber());
        verify(categoryService, times(1)).findAllByIds(anyCollection());
        verify(categoryService, never()).findById(anyLong());
        assertEquals(2, resp.getList().size());
        assertEquals("Tech", resp.getList().get(0).getCategoryName());
    }

    @Test
    void articleCreateForcesDraftStatus() {
        CmsArticleService articleService = mock(CmsArticleService.class);
        CmsCategoryService categoryService = mock(CmsCategoryService.class);
        AdminCmsConvertor convertor = mock(AdminCmsConvertor.class);
        CmsArticleController controller = new CmsArticleController(articleService, categoryService, convertor);

        SystemLoginUser editor = new SystemLoginUser();
        editor.setUserId(7L);
        editor.setUsername("editor");
        when(articleService.create(any())).thenAnswer(inv -> {
            CmsArticle arg = inv.getArgument(0);
            arg.setId(55L);
            return arg;
        });

        try (MockedStatic<LoginContext> loginContext = mockStatic(LoginContext.class)) {
            loginContext.when(LoginContext::getAdminUser).thenReturn(editor);
            AdminCmsArticleCreateRequest req = AdminCmsArticleCreateRequest.builder()
                    .categoryId(1L).title("Draft").slug("draft-slug").content("hello").build();

            Long id = controller.create(req);

            assertEquals(55L, id);
            ArgumentCaptor<CmsArticle> captor = ArgumentCaptor.forClass(CmsArticle.class);
            verify(articleService).create(captor.capture());
            assertEquals(CmsArticleStatus.DRAFT, captor.getValue().getStatus());
            assertEquals(7L, captor.getValue().getAuthorId());
        }
    }

    @Test
    void categoryListClampsPaginationAndUsesSingleAggregateCountQuery() {
        CmsCategoryService categoryService = mock(CmsCategoryService.class);
        CmsArticleService articleService = mock(CmsArticleService.class);
        AdminCmsConvertor convertor = mock(AdminCmsConvertor.class);
        CmsCategoryController controller = new CmsCategoryController(categoryService, articleService, convertor);

        CmsCategory c1 = new CmsCategory().setName("A").setSlug("a").setStatus(1);
        c1.setId(1L);
        CmsCategory c2 = new CmsCategory().setName("B").setSlug("b").setStatus(0);
        c2.setId(2L);
        when(categoryService.page(any(), isNull())).thenReturn(new PageImpl<>(List.of(c1, c2)));
        when(articleService.countAllByCategory()).thenReturn(Map.of(1L, 5L));
        when(convertor.toCategoryResponse(any())).thenAnswer(inv -> new AdminCmsCategoryResponse());

        AdminCmsCategoryListRequest req = new AdminCmsCategoryListRequest();
        req.setCurrentPage(-3);
        req.setPageSize(50_000);

        AdminPageResponse<AdminCmsCategoryResponse> resp = controller.list(req);

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(categoryService).page(pageableCaptor.capture(), isNull());
        assertEquals(100, pageableCaptor.getValue().getPageSize());
        assertEquals(0, pageableCaptor.getValue().getPageNumber());
        verify(articleService, times(1)).countAllByCategory();
        verify(articleService, never()).pageAll(any(), any(), any(), any());
        assertEquals(5L, resp.getList().get(0).getArticleCount());
        assertEquals(0L, resp.getList().get(1).getArticleCount());
    }

    @Test
    void cmsFileControllerRejectsSvgAndEnforcesBatchLimitAndConfiguredStorageType() throws Exception {
        FileStorageService storage = mock(FileStorageService.class);
        SysFileService sysFileService = mock(SysFileService.class);
        ArchForgeProperties props = new ArchForgeProperties();
        props.getFileStorage().setType("s3");
        CmsFileController controller = new CmsFileController(storage, sysFileService, props);

        when(sysFileService.create(any())).thenAnswer(inv -> {
            SysFile f = inv.getArgument(0);
            f.setFileId(101L);
            return f;
        });

        MockMultipartFile svg = new MockMultipartFile("file[]", "evil.svg", "image/svg+xml", "<svg onload=alert(1)/>".getBytes(
                StandardCharsets.UTF_8));
        MockMultipartFile png = new MockMultipartFile("file[]", "ok.png", "image/png", new byte[] {
                1, 2, 3, 4
        });

        try (MockedStatic<LoginContext> loginContext = mockStatic(LoginContext.class)) {
            loginContext.when(LoginContext::getAdminUserId).thenReturn(9L);

            ResponseEntity<Map<String, Object>> response = controller.uploadMarkdownImage(new MultipartFile[] {
                    svg, png
            });

            Map<String, Object> body = Objects.requireNonNull(response.getBody());
            @SuppressWarnings("unchecked")
            Map<String, Object> data = (Map<String, Object>) Objects.requireNonNull(body.get("data"));
            @SuppressWarnings("unchecked")
            List<String> errFiles = (List<String>) Objects.requireNonNull(data.get("errFiles"));
            @SuppressWarnings("unchecked")
            Map<String, String> succMap = (Map<String, String>) Objects.requireNonNull(data.get("succMap"));

            assertTrue(errFiles.contains("evil.svg"));
            assertTrue(succMap.containsKey("ok.png"));

            ArgumentCaptor<SysFile> savedCaptor = ArgumentCaptor.forClass(SysFile.class);
            verify(sysFileService, times(1)).create(savedCaptor.capture());
            assertEquals("s3", savedCaptor.getValue().getStorageType());
            assertEquals(9L, savedCaptor.getValue().getCreatorId());
            assertEquals("image/png", savedCaptor.getValue().getContentType());
            verify(storage, times(1)).upload(anyString(), any(), eq("image/png"), eq(4L));

            MultipartFile[] tooMany = new MultipartFile[CmsFileController.MAX_FILES_PER_REQUEST + 1];
            for (int i = 0; i < tooMany.length; i++) {
                tooMany[i] = png;
            }
            assertThrows(ResponseStatusException.class, () -> controller.uploadMarkdownImage(tooMany));
        }
    }
}
