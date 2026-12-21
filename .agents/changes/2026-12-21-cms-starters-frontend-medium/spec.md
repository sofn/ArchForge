# Spec: 扩展模块与双前端 Medium 项系统治理（M1–M18）

> **日期：** 2026-12-21
> **来源报告：** `codeplans/ArchForge/report/2026-12-21-cms-starters-frontend-audit.md`
> **范围：** 剩余全部 18 项 Medium（M1–M18），覆盖 `ArchForgeWeb`、`ArchForgeAdmin`、`ArchForge`（`archforge-starters`、`archforge-infrastructure`、`archforge-module-cms`、`archforge-server-admin`、`archforge-server-web`、`archforge-admin-user`）。

## 分批实施方案

### Batch 1 — `ArchForgeWeb`（M12, M13, M14, M15）
- **M12（`GET /api/auth/logout` 开放重定向）**：
  - 加固 `safeRedirectTarget(raw, origin)`：拒绝任何控制字符（`[\u0000-\u001f\u007f]`）与反斜杠，使用 `new URL(raw, origin)` 解析并校验 `parsed.origin === origin`，返回 `parsed.pathname + parsed.search`。
- **M13（Logout CSRF + BFF 写接口同源校验）**：
  - 在 `apps/web/src/lib/http/origin-check.ts` 新增 `isSameOriginMutation(request)`：对非 `GET`/`HEAD` 请求校验 `Sec-Fetch-Site`（拒绝 `cross-site` / `same-site`）与 `Origin`（若存在必须等于 `request.nextUrl.origin`；同源 SPA 与 Node 测试均满足）；应用于 `/api/proxy/[...path]` 写方法与 `/api/auth/{login,register,logout}` `POST`。
  - `GET /api/auth/logout` 仅清除本地 Cookie（供 SSR 死会话跳转回收），不再向后端发送跨站可触发的全局会话吊销请求（完整吊销保留在 `POST /api/auth/logout`）。
- **M14（限流器 IP 提取与内存上界）**：
  - `apps/web/src/lib/http/rate-limit.ts`：`clientIp()` 按可配置可信代理跳数（`TRUSTED_PROXY_HOPS`，默认 `0` 取 `x-real-ip` / 最右非伪造 hop，不再盲信最左 `x-forwarded-for`）；当 `buckets.size > MAX_TRACKED_KEYS` 且清理过期后仍超限时按 FIFO 淘汰最老键，确保内存严格有界。
- **M15（SSR 过期刷新保活 + 瞬时错误不误登出）**：
  - 新增 `GET /api/auth/refresh?redirect=...`（仅在持有 `refreshToken` 时执行单飞刷新、写回新 Cookie 并安全重定向回原路径，失败则转 `/api/auth/logout?redirect=/<locale>/login`）。
  - `UserLayout` 在收到 401 且存在 `auth.refreshToken` 时重定向至 `/api/auth/refresh?redirect=...`，无 `refreshToken` 时才跳 logout。
  - `AuthProvider.tsx` 将 `sessionInvalid` 收窄为 `authenticated && profileQuery.error instanceof ApiError && profileQuery.error.status === 401`，避免 5xx/429/网络波动触发误登出。

### Batch 2 — `ArchForgeAdmin`（M16, M17, M18）
- **M16（未勾选免登录时不在 `localStorage` 长期持久化 `refreshToken`）**：
  - `src/utils/auth.ts`：`isRemembered === false` 时将 `userKey`（含 `refreshToken`）写入 `sessionStorage` 而非 `localStorage`（`getToken()` / `removeToken()` 同步读写双存储并在未记住时清理遗留 `localStorage[userKey]`）。
- **M17（登出/切号状态清理 + `isOneOfArray` fail-closed + `initRouter` 异常兜底）**：
  - `src/store/modules/user.ts`：`logOut()` 同步重置 `avatar`、`nickname`，清理 `storageLocal().removeItem("async-routes")`。
  - `src/store/modules/permission.ts`：`clearAllCachePage()` 同步清空 `flatteningRoutes = []`。
  - `src/router/utils.ts`：`isOneOfArray(a, b)` 在 `b` 非数组时 fail-closed 返回 `false`；`initRouter()` 为 `getAsyncRoutes()` 补充 `.catch()` 兜底调用 `addPathMatch()` 并 `resolve(router)`，避免未捕获拒绝与永久卡死。
- **M18（`print.ts` 与 `ReSeamlessScroll` DOM XSS Sink 治理）**：
  - `src/utils/print.ts`：将 `textareas[k2].innerHTML = textareas[k2].value` 改为 `textareas[k2].textContent = textareas[k2].value`；`writeIframe` 使用 `DOMParser` 解析后移除 `<script>` 与 `on*` 属性并用 `doc.importNode` 注入安全节点，避免原始 `doc.write(content)`。
  - `src/components/ReSeamlessScroll/src/index.vue`：克隆节点经安全净化（剥离 `<script>` 与 `on*` 事件）再赋给 `copyHtml`。

### Batch 3 — `ArchForge` Starters & Infrastructure（M8, M9, M10, M11）
- **M8（`archforge-cache-starter` 事务一致性、Pub/Sub 边界、L1-only 加载与前缀/TTL 抖动）**：
  - `CompositeCache`：在 `TransactionSynchronizationManager.isSynchronizationActive()` 时将 L1 变更与 `CacheSyncBroadcaster` 广播延后至 `afterCommit()`；`putIfAbsent` 优先委托底层原子语义；`CompositeCacheManager` 按 cacheName 缓存 `CompositeCache` 实例。
  - `CacheSyncBroadcaster`：`applyLocally()` 校验 `cacheName` 非空且仅操作已存在的本地 L1 缓存（不动态创建任意新缓存），保存 `listenerId` 并在 `@PreDestroy` 反注册。
  - `CacheProperties` & `CacheAutoConfiguration`：支持 `keyPrefix`（默认结合 `spring.application.name` 或配置项隔离）与可选 `redisTtlJitter`（默认开启轻量随机抖动防雪崩）。
- **M9（`archforge-request-log-starter` 脱敏补齐、默认安全关闭与表单流保护）**：
  - `RequestLogProperties`：`includeRequestPayload` / `includeResponsePayload` 默认改为 `false`（在 `server-admin`/`server-web` `application-dev.yaml` 显式保留 `true`）；补充 `cookie`、`session`、`jwt`、`bearer`、`otp`、`totp`、`cvv`、`salt` 到默认 `maskFields`。
  - `RequestLogFilter`：
    - `maskJson()` 解码 `\uXXXX` 键名，且当敏感键的值为数组 `[...]` 或对象 `{...}` 时整体脱敏为 `"***"`（线性括号平衡扫描，无正则回溯）；
    - `maskForm()` 允许 `[`、`]`、`%` 键字符并支持嵌套/编码键名（如 `user[password]`）；
    - 停止包装 `application/x-www-form-urlencoded` 原始输入流（改为仅记录 `maskParameters(request.getParameterMap())`，防止破坏 Tomcat `@RequestParam` 绑定），并停止将未脱敏 `*xml*` 作为文本载荷入日志。
- **M10（`RequestLogFilter.realIp()` 支持 CIDR 与合法 IP 校验）**：
  - 在 `archforge-request-log-starter` 中支持 IPv4/IPv6 CIDR 匹配（与 `IpUtil` 语义一致），校验提取的 `X-Forwarded-For` hop 为合法 IP 字面量，不回退未校验的任意 `X-Real-IP`。
- **M11（`infrastructure.RequestLogFilter` 高基数标签与静态资源过滤修复）**：
  - 将 `http.method` 低基数标签归一化至标准 HTTP 方法白名单（其余归入 `"UNKNOWN"`）；
  - 静态资源判断改为按小写 `.ext` 后缀 `endsWith` 匹配；
  - 修正两处 `log.error("EngineException error: {}", ...)` 缺失 `{}` 占位符；
  - `DispatcherType.ERROR` 复用请求属性中已有的 `requestId`，不重复签发新 ID。

### Batch 4 — `ArchForge` CMS（M1–M7）
- **M1 + M4 + M6（软删一致、乐观锁、索引与 `LIKE` 转义 + Flyway `cms/V2`）**：
  - 新增 `archforge-module-cms/src/main/resources/db/migration/cms/V2__cms_indexes_and_constraints.sql`（幂等）：
    - 将 `cms_article.slug` / `cms_category.slug` 的全表 `UNIQUE` 替换为部分唯一索引 `WHERE deleted = 0`；
    - 为 `cms_article` 新增 `version BIGINT NOT NULL DEFAULT 0`（`cms_category` 同步加 `version`）支持 `@Version` 乐观锁；
    - 为 `cms_article` 新增复合/部分索引：`(status, publish_time DESC) WHERE deleted = 0`、`(category_id, status) WHERE deleted = 0`、`(author_id, create_time DESC) WHERE deleted = 0`；为 `cms_category` 新增 `(status, sort_order) WHERE deleted = 0`。
  - `CmsArticle` / `CmsCategory` 添加 `@Version private Long version;`；
  - `CmsArticleServiceImpl` / `CmsCategoryServiceImpl`：
    - `delete()` 改为软删（`setDeleted(true)` + `save`，且删除分类时按单次 `countByCategoryIdAndDeletedFalse` 校验）；
    - 全部查询（`findById`、`page`、`latest`、`validateCategory`、`update`、`publish`、`offline`）严格过滤 `deleted = false`；
    - `create()` / `checkSlugUnique()` 合并为单次 `findBySlugAndDeletedFalse`，并捕获 `DataIntegrityViolationException` 转为 `CmsException(CmsErrorCode.SLUG_EXISTS)`；
    - SQL `LIKE` 查询统一转义 `\`、`%`、`_`（`cb.like(..., '\\')`）。
- **M2（`WebCmsController` `coverImageFileId` 归属/公开性校验）**：
  - `SysFileService` 新增 `existingPublicIds(Collection<Long> ids)`（过滤 `deleted = false && publicVisible = true`）；
  - `WebCmsController.createArticle()` 若传入 `coverImageFileId`，校验文件存在、未删、图片 MIME、且 `publicVisible == true || authorId.equals(creatorId)`；
  - `toSummaryResponses()` 与 `buildFileUrl()` 仅渲染 `deleted == false && publicVisible == true` 的封面 URL，消除私有/已删文件存在性探测。
- **M3（隐藏分类 `status = 0` 隔离）**：
  - `CmsArticleServiceImpl.pagePublished()` 与 `findPublishedBySlug()` 通过 JPA Criteria 子查询 / 关联校验所属分类 `status = 1 && deleted = false`；
  - `WebCmsController.createArticle()` 校验目标分类存在、未删且 `isVisible()`。
- **M5（DTO 长度/格式校验、slug 截断与随机后缀、`toStatus` 400）**：
  - 为 CMS 5 个 create/update DTO 补齐匹配表结构的 `@Size`、`@Pattern`（slug 仅允许 `^[a-z0-9]+(?:-[a-z0-9]+)*$` 且不等于 `"me"`）与分类 `status` `@Min(0) @Max(1)`；
  - `WebCmsController.createArticle()` 将 `baseSlug` 截断至 ≤ 200 字符并拼 8 位随机十六进制后缀（替代裸 `currentTimeMillis`）；
  - `CmsArticleController.toStatus()` 非法值抛出 `ResponseStatusException(HttpStatus.BAD_REQUEST, ...)`。
- **M7（补齐 `arch-forge.web.public-url` 配置）**：
  - 在 `archforge-server-web/src/main/resources/application-{prod,staging}.yaml` 与 `archforge-server-admin/src/main/resources/application-staging.yaml` 补齐 `arch-forge.web.public-url: ${WEB_PUBLIC_URL:http://localhost:8081}`（prod 为 `${WEB_PUBLIC_URL}`）。

### Batch 5 — 契约同步、全量验证与归档
- `./gradlew generateOpenApi` + 同步双前端 `schema.d.ts`（如有变更）。
- 全量运行 `ArchForge` `./gradlew verify` + `ArchForgeWeb` & `ArchForgeAdmin` 全套门禁。
- 更新 `codeplans` 报告与交接文档，提交并推送。
