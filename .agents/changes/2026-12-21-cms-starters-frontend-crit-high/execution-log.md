# Execution Log: 扩展模块与双前端 Critical + High 修复

## 2026-12-21 — 归档与立项
- 已将 46 项只读审计发现归档至 `codeplans/ArchForge/report/2026-12-21-cms-starters-frontend-audit.md`（2 Critical / 18 High / 18 Medium / 8 Low）。
- 用户审批确认：H9 采用默认 `DRAFT` 待审 + 作者自预览 + `arch-forge.cms.web-auto-publish` 配置项；H10 采用状态变更收口至 `/publish` 与 `/offline`；批准 5 批次实施、验证并直接 push。

## 2026-12-21 — Batch 1（`ArchForgeWeb`: C1, H13, H14）
- 修复 `/api/proxy/[...path]/route.ts` 全局 `refreshInFlight`/`rotated`，改为 `Map<sha256(refreshToken), Promise<TokenBundle | null>>` 与请求局部 `TokenBundle`。
- 新增 `apps/web/src/lib/http/proxy-path.ts` 严格分段解码、拒绝穿越/空段/控制字符/非法编码、强制 `web/` 前缀白名单与归一化黑名单、`redirect: "manual"`。
- 在 `lib/http/shared.ts` 新增 `resolveSafeTokenHeaderName()`，覆盖 `proxy` / `logout` / `auth-cookies` / `server.ts`。
- 新增 `apps/web/src/app/api/proxy/[...path]/route.test.ts`（8 tests）。
- 验证：`pnpm --filter @archforge/web gen:api && pnpm test`（11 files / 37 tests PASS）、`pnpm lint`（0 warnings）、`pnpm typecheck` PASS、`pnpm build` PASS（12.24s）。

## 2026-12-21 — Batch 2（`ArchForgeAdmin`: H15–H18 + H10 前端适配）
- 新增 `src/components/ReIcon/src/sanitizeSvg.ts` + 单测，接入 `useRenderIcon` 净化原始 `<svg`。
- 移除 `tool/file`、`system/user`、`system/role`、`system/scheduler-job` 4 处 `ElMessageBox.confirm` 的 `dangerouslyUseHTMLString: true`，改为 Vue `h()` VNode。
- 新增 `src/layout/frameSrc.ts` + 单测，加固 `src/layout/frame.vue`（仅允许 `http:`/`https:`，增加 `sandbox` 与 `referrerpolicy="no-referrer"`）。
- 重构 `src/utils/http/index.ts` 为单飞 `refreshPromise` + 401 响应刷新与 `_retried` 防环，`auth.ts` 容错损坏 Cookie，修正 `tool/file/index.vue` 与 `cms/article/form.vue` 上传地址及 `src/api/chat.ts` 刷新重试。
- 适配 H10：移除文章表单状态单选框，表格 `OFFLINE` 行开放发布按钮并补齐 `v-perms`。
- 验证：`pnpm gen:api && pnpm test`（15 files / 50 tests PASS）、`pnpm lint`（ESLint + Prettier + Stylelint PASS）、`pnpm typecheck` PASS、`pnpm build` PASS（27.07s）。

## 2026-12-21 — Batch 3 & Batch 4（`ArchForge`: C2, H1–H12）
- Starters（C2, H1–H8）：
  - `RedissonAutoConfiguration` 显式配置 `StringCodec.INSTANCE`，修正 `spring.data.redis.ssl.enabled`/ACL/Lettuce 同步；新增 `SafeRedisTemplateAutoConfiguration` 消除 `server-web` 的 `JdkSerializationRedisSerializer`；`CacheSyncBroadcaster` 改用 `TypedJsonJackson3Codec`。
  - `RequestLogResponseWrapper` 移除 `getResponse()`、增加有界捕获与批量写入；`RequestLogRequestWrapper` 有界预读 + `SequenceInputStream`；`RequestLogRecord` 全字段清洗控制字符。
  - `CacheAutoConfiguration` 改用 `ObjectProvider` 可选注入，`CompositeCache.put(key, null)` 驱逐 L2 避免异常。
  - `DistributedLockAspect` / `DistributedLockService` 改用 `SimpleEvaluationContext` + fail-fast SpEL + `InterruptedException` 处理 + `@Order(HIGHEST_PRECEDENCE + 100)` + unlock 异常隔离 + 基本类型 `RETURN_NULL` 防御。
  - `TracingAutoConfiguration` 补齐 `management.tracing.enabled` 开关、`Tracer` 依赖、`destroyMethod = "close"`、W3C 传播；`AsyncConfig` 与 `ServerMonitorService` 补齐 MDC + OTel 上下文透传。
- CMS（H9–H12）：
  - 新增 `CmsContentSanitizer` 并在 `CmsArticleServiceImpl.create`/`update` 统一清洗；`WebCmsController.createArticle` 默认 `DRAFT`（`arch-forge.cms.web-auto-publish=false`）+ `@RateLimit` + 作者自预览草稿；新增 `WebSecurityHeadersFilter`。
  - 移除 `AdminCmsArticleCreateRequest`/`UpdateRequest` 的 `status` 字段，`CmsArticle.publish()` 支持 `OFFLINE -> PUBLISHED`，`update()` 保持原状态。
  - `CmsFileController` 统一接入 `FileUploadValidator.validateImage`（禁 SVG）、批量上限 10、`@RateLimit`、真实 `storageType`/`creatorId` 与规范 MIME。
  - 管理端 CMS 列表补齐分页钳制，新增 `CmsCategoryService.findAllByIds` 与 `CmsArticleService.countAllByCategory` 消除 N+1 / 2N+1。
- 契约同步与全量验证：
  - `./gradlew generateOpenApi` → `BUILD SUCCESSFUL in 49s`（`spec/openapi.yaml` 同步移除 `AdminCmsArticle{Create,Update}Request.status`，双前端 `schema.d.ts` 已同步）。
  - `./gradlew verify` → **BUILD SUCCESSFUL in 3m 36s**（311 tasks：compile + spotless + checkstyle + errorprone/nullaway + spotbugs + forbiddenapis + unit/integration tests + ArchUnit + JaCoCo 全量通过）。
