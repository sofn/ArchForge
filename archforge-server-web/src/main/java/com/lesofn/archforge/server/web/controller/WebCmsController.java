package com.lesofn.archforge.server.web.controller;

import com.lesofn.archforge.cms.api.domain.CmsArticle;
import org.jspecify.annotations.Nullable;
import com.lesofn.archforge.cms.api.enums.CmsArticleStatus;
import com.lesofn.archforge.cms.api.domain.CmsCategory;
import com.lesofn.archforge.cms.api.service.CmsArticleService;
import com.lesofn.archforge.cms.api.service.CmsCategoryService;
import com.lesofn.archforge.infrastructure.annotation.RateLimit;
import com.lesofn.archforge.infrastructure.auth.LoginContext;
import com.lesofn.archforge.server.web.dto.WebArticleCreateRequest;
import com.lesofn.archforge.server.web.dto.WebArticleDetailResponse;
import com.lesofn.archforge.server.web.dto.WebArticleSummaryResponse;
import com.lesofn.archforge.server.web.dto.WebCategoryResponse;
import com.lesofn.archforge.server.web.dto.WebPageResponse;
import com.lesofn.archforge.user.api.domain.SysFile;
import com.lesofn.archforge.user.api.service.SysFileService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Set;
import java.util.Objects;
import java.util.Map;
import java.util.HashMap;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/web")
@RequiredArgsConstructor
public class WebCmsController {

    private final CmsCategoryService categoryService;
    private final CmsArticleService articleService;
    private final SysFileService sysFileService;

    private static final int MAX_PAGE_SIZE = 100;

    @Value("${arch-forge.web.public-url:http://localhost:8081}")
    private String webPublicUrl;

    @Value("${arch-forge.cms.web-auto-publish:false}")
    private boolean webAutoPublish;

    @GetMapping("/categories")
    public List<WebCategoryResponse> getCategories() {
        List<CmsCategory> categories = categoryService.listVisible();
        Map<Long, Long> counts = articleService.countPublishedByCategory();
        return categories.stream()
                .map(c -> new WebCategoryResponse(c.getId(), c.getName(), c.getSlug(), c.getSortOrder(), counts
                        .getOrDefault(c.getId(), 0L)))
                .collect(Collectors.toList());
    }

    @GetMapping("/articles")
    public WebPageResponse<WebArticleSummaryResponse> getArticles(
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false, defaultValue = "1") int currentPage,
            @RequestParam(required = false, defaultValue = "10") int pageSize,
            @RequestParam(required = false) String keyword) {
        PageRequest pageRequest = PageRequest.of(
                Math.max(currentPage - 1, 0),
                Math.clamp(pageSize, 1, MAX_PAGE_SIZE),
                Sort.by("publishTime").descending());
        Page<CmsArticle> page = articleService.pagePublished(pageRequest, categoryId, keyword);
        List<WebArticleSummaryResponse> list = toSummaryResponses(page.getContent());
        return new WebPageResponse<>(list, page.getTotalElements(), page.getSize(), currentPage);
    }

    @GetMapping("/articles/{slug}")
    public WebArticleDetailResponse getArticle(@PathVariable String slug) {
        Optional<CmsArticle> articleOpt = articleService.findPublishedBySlug(slug);
        if (articleOpt.isEmpty()) {
            Long currentUserId = LoginContext.getWebUserId();
            if (currentUserId != null) {
                articleOpt = articleService.findBySlug(slug)
                        .filter(a -> currentUserId.equals(a.getAuthorId()));
            }
        }
        CmsArticle article = articleOpt
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "文章不存在"));
        CmsCategory category = categoryService.findById(article.getCategoryId()).orElse(null);
        return toDetailResponse(article, category);
    }

    @RateLimit(key = "web-cms-article-create", time = 60, maxCount = 5, limitType = RateLimit.LimitType.USER)
    @PostMapping("/articles")
    public Long createArticle(@RequestBody @Valid WebArticleCreateRequest request) {
        Long authorId = java.util.Objects.requireNonNull(LoginContext.getWebUserId());
        String baseSlug = request.getTitle().trim()
                .replaceAll("\\s+", "-")
                .replaceAll("[^a-zA-Z0-9-]", "")
                .toLowerCase(Locale.ROOT);
        if (baseSlug.isBlank()) {
            baseSlug = "article";
        }
        String slug = baseSlug + "-" + System.currentTimeMillis();
        CmsArticle article = new CmsArticle()
                .setCategoryId(request.getCategoryId())
                .setTitle(request.getTitle())
                .setSlug(slug)
                .setSummary(request.getSummary())
                .setContent(request.getContent())
                .setCoverImageFileId(request.getCoverImageFileId())
                .setAuthorId(authorId)
                .setStatus(webAutoPublish ? CmsArticleStatus.PUBLISHED : CmsArticleStatus.DRAFT);
        return articleService.create(article).getId();
    }

    @GetMapping("/user/articles")
    public WebPageResponse<WebArticleSummaryResponse> myArticles(
            @RequestParam(required = false, defaultValue = "1") int currentPage,
            @RequestParam(required = false, defaultValue = "10") int pageSize) {
        Long authorId = java.util.Objects.requireNonNull(LoginContext.getWebUserId());
        PageRequest pageRequest = PageRequest.of(
                Math.max(currentPage - 1, 0),
                Math.clamp(pageSize, 1, MAX_PAGE_SIZE),
                Sort.by("createTime").descending());
        Page<CmsArticle> page = articleService.pageByAuthorId(pageRequest, authorId);
        List<WebArticleSummaryResponse> list = toSummaryResponses(page.getContent());
        return new WebPageResponse<>(list, page.getTotalElements(), page.getSize(), currentPage);
    }

    /** One lookup per distinct category and one for all covers — not one of each per article. */
    private List<WebArticleSummaryResponse> toSummaryResponses(List<CmsArticle> articles) {
        Set<Long> covers = sysFileService.existingIds(articles.stream()
                .map(CmsArticle::getCoverImageFileId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet()));
        Map<Long, String> categoryNames = new HashMap<>();
        return articles.stream().map(article -> {
            Long coverId = article.getCoverImageFileId();
            String coverUrl = coverId != null && covers.contains(coverId) ? webPublicUrl + "/web/file/" + coverId : "";
            String categoryName = categoryNames.computeIfAbsent(article.getCategoryId(), id -> categoryService
                    .findById(id).map(CmsCategory::getName).orElse(""));
            return new WebArticleSummaryResponse(article.getId(), article.getTitle(), article.getSlug(), article
                    .getSummary(), coverId, coverUrl, categoryName, article.getPublishTime());
        }).collect(Collectors.toList());
    }

    private WebArticleDetailResponse toDetailResponse(CmsArticle article, @Nullable CmsCategory category) {
        String coverUrl = buildFileUrl(article.getCoverImageFileId());
        return new WebArticleDetailResponse(article.getId(), article.getTitle(), article.getSlug(), article
                .getSummary(), article.getContent(), article.getCoverImageFileId(), coverUrl, category != null ? category
                        .getId() : null, category != null ? category.getName() : "", category != null ? category.getSlug()
                                : "", article.getPublishTime(), article.getCreateTime());
    }

    private String buildFileUrl(Long fileId) {
        if (fileId == null) {
            return "";
        }
        Optional<SysFile> fileOpt = sysFileService.findById(fileId);
        return fileOpt.isPresent() ? webPublicUrl + "/web/file/" + fileId : "";
    }
}
