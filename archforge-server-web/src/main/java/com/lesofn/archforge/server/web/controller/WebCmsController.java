package com.lesofn.archforge.server.web.controller;

import com.baomidou.dynamic.datasource.annotation.DS;
import com.lesofn.archforge.cms.api.domain.CmsArticle;
import com.lesofn.archforge.cms.api.domain.CmsCategory;
import com.lesofn.archforge.cms.api.service.CmsArticleService;
import com.lesofn.archforge.cms.api.service.CmsCategoryService;
import com.lesofn.archforge.infrastructure.annotation.Idempotent;
import com.lesofn.archforge.infrastructure.annotation.IdempotentType;
import com.lesofn.archforge.infrastructure.annotation.RateLimit;
import com.lesofn.archforge.infrastructure.auth.LoginContext;
import com.lesofn.archforge.server.web.dto.WebArticleCreateRequest;
import com.lesofn.archforge.server.web.dto.WebArticleDetailResponse;
import com.lesofn.archforge.server.web.dto.WebArticleSummaryResponse;
import com.lesofn.archforge.server.web.dto.WebArticleUpdateRequest;
import com.lesofn.archforge.server.web.dto.WebCategoryResponse;
import com.lesofn.archforge.server.web.dto.WebPageResponse;
import com.lesofn.archforge.user.api.domain.SysFile;
import com.lesofn.archforge.user.api.service.SysFileService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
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

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_BASE_SLUG_LENGTH = 200;

    private final CmsCategoryService categoryService;
    private final CmsArticleService articleService;
    private final SysFileService sysFileService;

    @Value("${arch-forge.web.public-url:http://localhost:8081}")
    private String webPublicUrl;

    @Value("${arch-forge.cms.web-auto-publish:false}")
    private boolean webAutoPublish;

    /**
     * The two public lists read from the replica when one is configured ({@code slave}); without one they fall back
     * to the primary. The detail does not: an author who just saved must read back the new content and version.
     */
    @DS("slave")
    @GetMapping("/categories")
    public List<WebCategoryResponse> getCategories() {
        List<CmsCategory> categories = categoryService.listVisible();
        Map<Long, Long> counts = articleService.countPublishedByCategory();
        return categories.stream()
                .map(c -> new WebCategoryResponse(c.getId(), c.getName(), c.getSlug(), c.getSortOrder(), counts
                        .getOrDefault(c.getId(), 0L)))
                .collect(Collectors.toList());
    }

    @DS("slave")
    @GetMapping("/articles")
    public WebPageResponse<WebArticleSummaryResponse> getArticles(
            @RequestParam(required = false) @Nullable Long categoryId,
            @RequestParam(required = false, defaultValue = "1") int currentPage,
            @RequestParam(required = false, defaultValue = "10") int pageSize,
            @RequestParam(required = false) @Nullable String keyword) {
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

    /** The client first asks GET /web/idempotent/token and sends it as X-Idempotent-Token: a retry cannot post twice. */
    @Idempotent(type = IdempotentType.TOKEN)
    @RateLimit(key = "web-cms-article-create", time = 60, maxCount = 5, limitType = RateLimit.LimitType.USER)
    @PostMapping("/articles")
    public Long createArticle(@RequestBody @Valid WebArticleCreateRequest request) {
        Long authorId = Objects.requireNonNull(LoginContext.getWebUserId());
        CmsCategory category = categoryService.findById(request.getCategoryId())
                .filter(CmsCategory::isVisible)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "分类不存在或不可用"));
        if (request.getCoverImageFileId() != null) {
            validateCoverImage(request.getCoverImageFileId(), authorId);
        }

        String slug = buildUniqueSlug(request.getTitle());
        CmsArticle article = new CmsArticle()
                .setCategoryId(category.getId())
                .setTitle(request.getTitle())
                .setSlug(slug)
                .setSummary(request.getSummary())
                .setContent(request.getContent())
                .setCoverImageFileId(request.getCoverImageFileId())
                .setAuthorId(authorId);
        if (webAutoPublish) {
            article.publish();
        }
        return articleService.create(article).getId();
    }

    @RateLimit(key = "web-cms-article-update", time = 60, maxCount = 20, limitType = RateLimit.LimitType.USER)
    @PutMapping("/user/articles/{id}")
    public Boolean updateArticle(@PathVariable Long id, @RequestBody @Valid WebArticleUpdateRequest request) {
        Long authorId = Objects.requireNonNull(LoginContext.getWebUserId());
        CmsCategory category = categoryService.findById(request.getCategoryId())
                .filter(CmsCategory::isVisible)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "分类不存在或不可用"));
        if (request.getCoverImageFileId() != null) {
            validateCoverImage(request.getCoverImageFileId(), authorId);
        }
        CmsArticle changes = new CmsArticle()
                .setId(id)
                .setCategoryId(category.getId())
                .setTitle(request.getTitle())
                .setSummary(request.getSummary())
                .setContent(request.getContent())
                .setCoverImageFileId(request.getCoverImageFileId());
        changes.setUpdaterId(authorId);
        articleService.reviseByAuthor(authorId, changes, request.getVersion());
        return true;
    }

    @DeleteMapping("/user/articles/{id}")
    public Boolean deleteArticle(@PathVariable Long id) {
        articleService.deleteByAuthor(Objects.requireNonNull(LoginContext.getWebUserId()), id);
        return true;
    }

    @GetMapping("/user/articles")
    public WebPageResponse<WebArticleSummaryResponse> myArticles(
            @RequestParam(required = false, defaultValue = "1") int currentPage,
            @RequestParam(required = false, defaultValue = "10") int pageSize) {
        Long authorId = Objects.requireNonNull(LoginContext.getWebUserId());
        PageRequest pageRequest = PageRequest.of(
                Math.max(currentPage - 1, 0),
                Math.clamp(pageSize, 1, MAX_PAGE_SIZE),
                Sort.by("createTime").descending());
        Page<CmsArticle> page = articleService.pageByAuthorId(pageRequest, authorId);
        List<WebArticleSummaryResponse> list = toSummaryResponses(page.getContent());
        return new WebPageResponse<>(list, page.getTotalElements(), page.getSize(), currentPage);
    }

    private void validateCoverImage(Long fileId, Long authorId) {
        SysFile file = sysFileService.findById(fileId)
                .filter(f -> !Boolean.TRUE.equals(f.getDeleted()))
                .filter(f -> Boolean.TRUE.equals(f.getPublicVisible()) || authorId.equals(f.getCreatorId()))
                .filter(f -> {
                    String ct = f.getContentType();
                    return ct != null && ct.toLowerCase(Locale.ROOT).startsWith("image/") && !ct.toLowerCase(Locale.ROOT)
                            .contains("svg");
                })
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "封面图片不存在或无权使用"));
        if (file.getFileId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "封面图片无效");
        }
    }

    static String buildUniqueSlug(String title) {
        String baseSlug = trimDashes(title.trim()
                .replaceAll("\\s+", "-")
                .replaceAll("[^a-zA-Z0-9-]", "")
                .replaceAll("-{2,}", "-")
                .toLowerCase(Locale.ROOT));
        if (baseSlug.isBlank() || "me".equals(baseSlug)) {
            baseSlug = "article";
        }
        if (baseSlug.length() > MAX_BASE_SLUG_LENGTH) {
            baseSlug = trimDashes(baseSlug.substring(0, MAX_BASE_SLUG_LENGTH));
        }
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        return baseSlug + "-" + suffix;
    }

    private static String trimDashes(String value) {
        int start = 0;
        int end = value.length();
        while (start < end && value.charAt(start) == '-') {
            start++;
        }
        while (end > start && value.charAt(end - 1) == '-') {
            end--;
        }
        return value.substring(start, end);
    }

    /** Batch-load visible categories and publicly visible cover files in one query each. */
    private List<WebArticleSummaryResponse> toSummaryResponses(List<CmsArticle> articles) {
        Set<Long> covers = sysFileService.existingPublicIds(articles.stream()
                .map(CmsArticle::getCoverImageFileId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet()));
        Set<Long> categoryIds = articles.stream()
                .map(CmsArticle::getCategoryId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, CmsCategory> categories = categoryService.findAllByIds(categoryIds);
        return articles.stream().map(article -> {
            Long coverId = article.getCoverImageFileId();
            String coverUrl = coverId != null && covers.contains(coverId) ? webPublicUrl + "/web/file/" + coverId : "";
            CmsCategory cat = categories.get(article.getCategoryId());
            String categoryName = cat != null ? cat.getName() : "";
            return new WebArticleSummaryResponse(article.getId(), article.getTitle(), article.getSlug(), article
                    .getSummary(), coverId, coverUrl, categoryName, article.getPublishTime(), article.getStatus()
                            .getCode(), article.getRejectReason());
        }).collect(Collectors.toList());
    }

    private WebArticleDetailResponse toDetailResponse(CmsArticle article, @Nullable CmsCategory category) {
        String coverUrl = buildFileUrl(article.getCoverImageFileId());
        return new WebArticleDetailResponse(article.getId(), article.getTitle(), article.getSlug(), article
                .getSummary(), article.getContent(), article.getCoverImageFileId(), coverUrl, category != null ? category
                        .getId() : null, category != null ? category.getName() : "", category != null ? category.getSlug()
                                : "", article.getPublishTime(), article.getCreateTime(), article.getStatus().getCode(), article
                                        .getRejectReason(), article.getVersion());
    }

    private String buildFileUrl(@Nullable Long fileId) {
        if (fileId == null) {
            return "";
        }
        Optional<SysFile> fileOpt = sysFileService.findById(fileId)
                .filter(f -> !Boolean.TRUE.equals(f.getDeleted()) && Boolean.TRUE.equals(f.getPublicVisible()));
        return fileOpt.isPresent() ? webPublicUrl + "/web/file/" + fileId : "";
    }
}
