# Execution Log: 扩展模块与双前端 Medium 项系统治理（M1–M18）

## 2026-12-21 — 实施与全量验证
- **Batch 1 (`ArchForgeWeb`: M12–M15)**：
  - 新增 `lib/http/origin-check.ts`（`safeRedirectTarget` 阻断 `\t`/`\r`/`\n`/`\` 与跨源重定向；`isSameOriginMutation` 校验 `Origin`/`Sec-Fetch-Site`），保护 `/api/proxy/*` 非 GET/HEAD 及 `/api/auth/{login,register,logout}` POST；`GET /api/auth/logout` 收敛为仅清本地 Cookie。
  - 加固 `lib/http/rate-limit.ts`：`clientIp()` 改按可信代理跳数（`TRUSTED_PROXY_HOPS`）自右取真实客户端 IP，并加 `MAX_TRACKED_KEYS` FIFO 硬上限淘汰。
  - 新增 `GET /api/auth/refresh` 续期跳板，`UserLayout` 在持有 `refreshToken` 时走无感续期（`proxy.ts` 注入 `x-pathname`），`AuthProvider` 仅在 `ApiError(401)` 时登出。
  - 新增 `lib/http/security.test.ts`（8 tests）。验证：`pnpm --filter @archforge/web gen:api && pnpm test`（12 files / 45 tests PASS）、`pnpm lint`（0 warnings）、`pnpm typecheck` PASS、`pnpm build` PASS（11.31s）。
- **Batch 2 (`ArchForgeAdmin`: M16–M18)**：
  - `src/utils/auth.ts` 新增 `getStoredUserInfo()`，`isRemembered=false` 时将 `user-info`（含 `refreshToken`）存入 `sessionStorage` 并清理遗留 `localStorage`。
  - `user.ts` `logOut()` 补齐清空 `avatar`/`nickname`/`async-routes`；`permission.ts` `clearAllCachePage()` 清空 `flatteningRoutes`；`router/utils.ts` 将 `isOneOfArray` 改为 fail-closed 且为 `initRouter()` 增加 `.catch()` 兜底。
  - `print.ts` 改为 `textarea.textContent` 与 `DOMParser` 剥离脚本/事件后 `importNode` 注入；`ReSeamlessScroll` 克隆节点剥离脚本/事件。
  - 验证：`pnpm gen:api && pnpm test`（15 files / 51 tests PASS）、`pnpm lint` PASS、`pnpm typecheck` PASS、`pnpm build` PASS。
- **Batch 3 (`ArchForge` Starters & Infrastructure: M8–M11)**：
  - `archforge-cache-starter`：`CompositeCache` 事务活跃时延后 L1 与广播至 `afterCommit()`；`CacheSyncBroadcaster` 忽略未知 `cacheName` 并 `@PreDestroy` 反注册；`CompositeCacheManager` 缓存包装实例；`CacheAutoConfiguration` 增加应用命名空间前缀与 TTL 随机抖动。
  - `archforge-request-log-starter`：`include*Payload` 默认关闭（`application-dev.yaml` 显式开启），扩充默认脱敏词，`maskJson` 支持数组/对象与 `\uXXXX` 键，`maskForm` 支持 `[]%`，停止包装 form/xml 流；`realIp()` 支持 IPv4/IPv6 CIDR 与合法 IP 字面量校验。
  - `archforge-infrastructure`：`RequestLogFilter` 归一化 `http.method` 至标准集合、按后缀匹配静态资源扩展名、补齐 `log.error` `{}` 占位符、`/error` 复用 `requestId`。
- **Batch 4 (`ArchForge` CMS: M1–M7)**：
  - 新增 `cms/V2__cms_indexes_and_constraints.sql`：将 `slug` 全表唯一替换为 `WHERE deleted = 0` 部分唯一索引，补齐 `version` 乐观锁列及 4 条高频二级索引；`CmsArticle`/`CmsCategory` 加 `@Version`。
  - 统一软删与全路径 `deleted = false` 过滤、单次 slug 查重 + 捕获 `DataIntegrityViolationException` 转 `SLUG_EXISTS`、`LIKE` 通配符转义。
  - `SysFileService` 新增 `existingPublicIds`；`WebCmsController` 校验 `coverImageFileId` 公开性/归属并仅暴露公开封面；公开文章查询与 C 端投稿严格隔离隐藏分类（`status = 0`）。
  - 补齐 5 个 CMS DTO `@Size`/`@Pattern`/`@Min`/`@Max`、`WebCmsController.buildUniqueSlug` 截断 + 8 位随机十六进制后缀、`toStatus` 返回 400、补齐 prod/staging `arch-forge.web.public-url` 与 `docker/docker-compose.prod.yml` `backend-web` `WEB_PUBLIC_URL`。
- **全量验证**：
  - `./gradlew generateOpenApi` PASS，`spec/openapi.yaml` 及双前端 `schema.d.ts` 已同步；
  - `./gradlew verify` → **BUILD SUCCESSFUL in 2m 36s**（311 tasks 全量通过，含 JaCoCo 覆盖率底线与 `DeploymentArtifactsConsistencyTest`）。
