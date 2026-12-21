package com.lesofn.archforge.server.admin.controller.cms;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckPermission;
import com.lesofn.archforge.cms.api.domain.CmsCategory;
import com.lesofn.archforge.cms.api.service.CmsArticleService;
import com.lesofn.archforge.cms.api.service.CmsCategoryService;
import com.lesofn.archforge.infrastructure.annotation.Log;
import com.lesofn.archforge.infrastructure.auth.LoginContext;
import com.lesofn.archforge.infrastructure.auth.stp.StpAdminUtil;
import com.lesofn.archforge.server.admin.convertor.AdminCmsConvertor;
import com.lesofn.archforge.server.admin.dto.AdminPageResponse;
import com.lesofn.archforge.server.admin.dto.request.AdminCmsCategoryCreateRequest;
import com.lesofn.archforge.server.admin.dto.request.AdminCmsCategoryListRequest;
import com.lesofn.archforge.server.admin.dto.request.AdminCmsCategoryUpdateRequest;
import com.lesofn.archforge.server.admin.dto.request.IdRequest;
import com.lesofn.archforge.server.admin.dto.response.AdminCmsCategoryResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/admin/cms/category")
@SaCheckLogin(type = StpAdminUtil.TYPE)
@RequiredArgsConstructor
public class CmsCategoryController {

    private static final int MAX_PAGE_SIZE = 100;

    private final CmsCategoryService categoryService;
    private final CmsArticleService articleService;
    private final AdminCmsConvertor adminCmsMapper;

    @SaCheckPermission(value = "cms:category:list", type = StpAdminUtil.TYPE)
    @PostMapping
    public AdminPageResponse<AdminCmsCategoryResponse> list(@RequestBody @Valid AdminCmsCategoryListRequest request) {
        int currentPage = Math.max(Objects.requireNonNullElse(request.getCurrentPage(), 1), 1);
        int pageSize = Math.clamp(Objects.requireNonNullElse(request.getPageSize(), 10), 1, MAX_PAGE_SIZE);
        PageRequest pageRequest = PageRequest.of(currentPage - 1, pageSize, Sort.by("sortOrder").ascending());
        Page<CmsCategory> page = categoryService.page(pageRequest, request.getName());
        Map<Long, Long> articleCounts = articleService.countAllByCategory();
        List<AdminCmsCategoryResponse> list = page.getContent().stream()
                .map(category -> toResponse(category, articleCounts))
                .collect(Collectors.toList());
        return AdminPageResponse.of(list, page.getTotalElements(), page.getSize(), currentPage);
    }

    @Log(module = "CMS分类管理", summary = "创建分类")
    @SaCheckPermission(value = "cms:category:add", type = StpAdminUtil.TYPE)
    @PostMapping("/create")
    public Long create(@RequestBody @Valid AdminCmsCategoryCreateRequest request) {
        CmsCategory category = new CmsCategory()
                .setName(request.getName())
                .setSlug(request.getSlug())
                .setSortOrder(Objects.requireNonNullElse(request.getSortOrder(), 0))
                .setStatus(Objects.requireNonNullElse(request.getStatus(), 1));
        category.setCreatorId(LoginContext.getAdminUserId());
        return categoryService.create(category).getId();
    }

    @Log(module = "CMS分类管理", summary = "更新分类")
    @SaCheckPermission(value = "cms:category:edit", type = StpAdminUtil.TYPE)
    @PutMapping("/update")
    public Boolean update(@RequestBody @Valid AdminCmsCategoryUpdateRequest request) {
        CmsCategory category = new CmsCategory()
                .setId(request.getId())
                .setName(request.getName())
                .setSlug(request.getSlug())
                .setSortOrder(Objects.requireNonNullElse(request.getSortOrder(), 0))
                .setStatus(Objects.requireNonNullElse(request.getStatus(), 1));
        category.setUpdaterId(LoginContext.getAdminUserId());
        categoryService.update(category);
        return true;
    }

    @Log(module = "CMS分类管理", summary = "删除分类")
    @SaCheckPermission(value = "cms:category:remove", type = StpAdminUtil.TYPE)
    @PostMapping("/delete")
    public Boolean delete(@RequestBody @Valid IdRequest request) {
        categoryService.delete(request.getId());
        return true;
    }

    private AdminCmsCategoryResponse toResponse(CmsCategory category, Map<Long, Long> articleCounts) {
        AdminCmsCategoryResponse response = adminCmsMapper.toCategoryResponse(category);
        response.setStatusLabel(category.isVisible() ? "显示" : "隐藏");
        response.setArticleCount(articleCounts.getOrDefault(category.getId(), 0L));
        return response;
    }
}
