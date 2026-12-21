# Execution Log: 扩展模块与双前端 Low 项收尾清理（L1–L8）

## 2026-12-21 — 实施与全量验证
- **`ArchForgeWeb`（L6–L7）**：
  - `apps/web/src/app/api/revalidate/route.ts` 改为仅接受 `Authorization: Bearer` / `X-Revalidate-Secret` 请求头并使用 `crypto.timingSafeEqual` 常量时间比较，拒绝 query string 传密钥；新增回归测试。
  - `apps/web/next.config.ts` 在生产环境添加 `Strict-Transport-Security: max-age=31536000; includeSubDomains`。
  - `write/page.tsx` 移除 `image/svg+xml`；`profile/page.tsx` 补齐客户端图片类型/大小校验与错误提示。
  - 验证：`pnpm test`（12 files / 46 tests PASS）、`pnpm lint`（0 warnings）、`pnpm typecheck` PASS、`pnpm build` PASS（9.55s）。
- **`ArchForgeAdmin`（L8）**：
  - `SidebarLinkItem.vue`、`views/login/index.vue`、`layout/components/lay-footer/index.vue` 全部补齐 `rel="noopener noreferrer"`。
  - `public/platform-config.json` 清空硬编码演示 `amapKey`。
  - 验证：`pnpm test`（15 files / 51 tests PASS）、`pnpm lint` PASS、`pnpm typecheck` PASS、`pnpm build` PASS。
- **`ArchForge`（L1–L5）**：
  - `RedisJsonSerializers` 拒绝空/空白/非包限定前缀并补单测；`RequestLogAutoConfiguration` 暴露可替换 `requestLogSink` Bean 并补 `@ConditionalOnMissingBean`；`DistributedLockAutoConfiguration` 补 `@ConditionalOnMissingBean`；`LockType.formatKey` 隔离不同锁类型 Redis key 前缀。
  - `CmsCategoryRepository`/`CmsCategoryServiceImpl` 对 `listVisible()` 施加 Top200 上限；对齐 `CmsArticle` 与 Web CMS DTO `@Nullable` 注解；`CmsArticleStatus` 引入显式 `code` 与 `fromCode`（`AdminCmsConvertor` 与 `CmsArticleController` 脱离 `ordinal()`）；CMS 写接口补齐 `@Log` 审计与 `creatorId`/`updaterId`；`data-admin-cms.sql` 按钮 `menu_type` 对齐为 `1`。
  - 验证：`./gradlew verify` PASS、`./gradlew generateOpenApi` PASS（`spec/openapi.yaml` 0 diff）。
