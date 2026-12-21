# Spec: 扩展模块与双前端 Low 项收尾清理（L1–L8）

> **日期：** 2026-12-21
> **来源报告：** `codeplans/ArchForge/report/2026-12-21-cms-starters-frontend-audit.md`
> **范围：** 剩余全部 8 项 Low（L1–L8），覆盖 `ArchForge`、`ArchForgeWeb`、`ArchForgeAdmin`。

## 修复清单

1. **L1 (`CMS` — 读事务与边界防御)**：`CmsArticleServiceImpl`/`CmsCategoryServiceImpl` 类级 `@Transactional(readOnly = true)`、`WebCmsController` 批量查分类、`latest(limit)` 边界钳制已在 M1–M7 落地；本次补充 `listVisible()` 上限保护（例如 `findTop200ByStatusAndDeletedFalseOrderBySortOrderAsc` 或流上限）。
2. **L2 (`CMS` — JSpecify `@NullMarked` / `@Nullable` 对齐)**：对齐 `CmsArticle`、`WebArticleDetailResponse`、`WebArticleSummaryResponse` 等字段 `@Nullable` 注解（`summary`/`coverImageFileId`/`authorId`/`publishTime` 标 `@Nullable`）。
3. **L3 (`CMS` — 显式状态码、`@Log`、审计字段与 `data-admin-cms.sql`)**：
   - `CmsArticleStatus` 新增显式 `int code`（`DRAFT(0)`, `PUBLISHED(1)`, `OFFLINE(2)`）及 `fromCode(int)`，`AdminCmsConvertor` 与 `CmsArticleController.toStatus` 改用显式 `code`（脱离 fragile `ordinal()`）；
   - 管理端 CMS 写接口补齐 `@Log` 操作审计并写入 `creatorId`/`updaterId`；
   - `data-admin-cms.sql` 按钮行 114–121 修正 `menu_type = 1`（对齐 V18 与 `spec/enums.yaml`）。
4. **L4 (`redisson-starter`)**：`RedisJsonSerializers.typeValidator()` 拒绝空/空白/不含 `.` 的宽泛前缀（防止 `""` 静默放行全量类），并补单测。
5. **L5 (`starters`)**：
   - `RequestLogAutoConfiguration` 暴露可替换的 `@ConditionalOnMissingBean` `Consumer<RequestLogRecord>` Bean 及 filter registration `@ConditionalOnMissingBean`；
   - `DistributedLockAutoConfiguration` 补齐 `@ConditionalOnMissingBean`；
   - `DistributedLockAspect` / `DistributedLockService` 按 `LockType` 隔离锁 key 前缀（`REENTRANT` 保持 `arch:lock:` 兼容，其他类型加 `:<type>:`），防止同 key 混用 `LockType` 引发 Redis `WRONGTYPE`。
6. **L6 (`ArchForgeWeb`)**：`/api/revalidate` 优先从 `Authorization: Bearer <secret>` 或 `X-Revalidate-Secret` 读取密钥（不再仅靠 URL query 泄露至访问日志），采用 `crypto.timingSafeEqual` 常量时间比较，并补单测。
7. **L7 (`ArchForgeWeb`)**：`next.config.ts` 生产环境增加 `Strict-Transport-Security: max-age=31536000; includeSubDomains`；`write/page.tsx` 移除 `image/svg+xml`；`profile/page.tsx` 补齐客户端图片类型/大小校验与错误提示。
8. **L8 (`ArchForgeAdmin`)**：补齐 `SidebarLinkItem.vue`、`views/login/index.vue`、`layout/components/lay-footer/index.vue` 的 `rel="noopener noreferrer"`；清空 `public/platform-config.json` 中硬编码的演示 `amapKey`。
