# Spec: 扩展模块与双前端 Critical + High 安全/可靠性修复

> **日期：** 2026-12-21
> **来源报告：** `codeplans/ArchForge/report/2026-12-21-cms-starters-frontend-audit.md`
> **范围：** 2 个 Critical（C1–C2）+ 18 个 High（H1–H18），覆盖 `ArchForgeWeb`、`ArchForgeAdmin`、`ArchForge`（`archforge-starters` + `archforge-module-cms` + `server-admin` / `server-web` / `infrastructure`）。

## 设计原则与约束

1. **严格 TDD 与最小必要变更**：每个修复项配套针对性单测/集成测试（先复现故障再验证修复），不引入无关重构。
2. **跨仓契约同步**：若 `ArchForge` OpenAPI 发生任何变化，执行 `./gradlew generateOpenApi` 并同步 `ArchForgeAdmin` / `ArchForgeWeb` 的 `schema.d.ts`。
3. **不绕过任何门禁**：
   - `ArchForge`：`./gradlew verify`（Spotless / Checkstyle / Error Prone + NullAway + UnusedVariable / SpotBugs / ForbiddenApis / ArchUnit / 单元+Testcontainers 集成测试 / JaCoCo）。
   - `ArchForgeWeb`：`pnpm lint`、`pnpm typecheck`、`pnpm test`、`pnpm build`。
   - `ArchForgeAdmin`：`pnpm lint`、`pnpm typecheck`、`pnpm test`、`pnpm build`。
4. **Java 规范**：严禁 `var`、严禁 `hutool-all`、严禁字段注入、严格维护 `@NullMarked`/`@Nullable`、提交信息禁止 `Co-Authored-By`。

## 分批实施方案

### Batch 1 — `ArchForgeWeb`（C1, H13, H14）
- **C1（跨用户会话劫持 / Token 串号）**：
  - 移除 `apps/web/src/app/api/proxy/[...path]/route.ts` 模块级 `refreshInFlight` 与 `rotated`。
  - 使用 `Map<string, Promise<TokenBundle | null>>`（key 为 `crypto.createHash("sha256").update(refreshToken).digest("hex")`）对同一 `refreshToken` 做并发单飞刷新，`.finally()` 立即清理；返回值直接作为请求局部变量用于重试与 `setAuthCookies`。
- **H13（代理路径归一化、前缀白名单、黑名单防绕过与 `redirect: "manual"`）**：
  - 新增 `normalizeProxyPath()`：校验非法 percent-encoding（返回 400）、拒绝空段 / `.` / `..` / 反斜杠 / 控制字符、强制首段 `segments[0] === "web"`、用归一化小写路径匹配 `PROXY_BLOCKLIST`（返回 404）。
  - 使用 `new URL` 构造上游目标并校验 `target.origin === new URL(API_BASE).origin`，`fetch` 传入 `redirect: "manual"`。
- **H14（`tokenName` Cookie 请求头注入防护）**：
  - 在 `apps/web/src/lib/http/shared.ts` 新增 `resolveSafeTokenHeaderName(raw?: string)`，仅允许白名单 `Authorization` / `satoken`，其余回退 `Authorization`，应用于 `proxy/[...path]/route.ts`、`auth/logout/route.ts` 与 `lib/http/server.ts`。

### Batch 2 — `ArchForgeAdmin`（H15, H16, H17, H18）
- **H15（`useRenderIcon` 原始 SVG XSS）**：
  - 在 `src/components/ReIcon/src/hooks.ts` 中新增基于 `DOMParser("image/svg+xml")` 的严格 SVG 白名单净化器（允许安全矢量元素与无害几何/样式属性，移除 `<script>`/`<foreignObject>`/`<use>` 外部 href、全部 `on*` 事件与 `javascript:`/`data:` 属性）；解析错误或非 `<svg>` 根元素直接返回空节点。
- **H16（4 处 `ElMessageBox.confirm` `dangerouslyUseHTMLString` XSS）**：
  - 改造 `src/views/tool/file/utils/hook.tsx`、`src/views/system/user/utils/hook.tsx`、`src/views/system/role/utils/hook.tsx`、`src/views/system/scheduler-job/utils/hook.tsx`，移除 `dangerouslyUseHTMLString: true`，改用 `h()` VNode 渲染加粗名称。
- **H17（`frameSrc` 协议校验与 `<iframe sandbox>`）**：
  - 在 `src/layout/frame.vue` 中统一通过 `resolveSafeFrameSrc()` 校验 URL（仅允许 `http:` / `https:` 协议，拒绝 `javascript:`/`data:` 等），为 `<iframe>` 添加 `sandbox="allow-scripts allow-same-origin allow-forms allow-popups"` 与 `referrerpolicy="no-referrer"`。
- **H18（Axios 401 刷新、刷新死锁、Cookie 边界与上传地址修复）**：
  - `src/utils/auth.ts`：`getToken()` 加 `try/catch` 解析容错，非法 Cookie 自动清理并返回 `null`。
  - `src/utils/http/index.ts`：
    - `doRefreshToken()` 在置 `isRefreshing = true` 前校验 `data?.refreshToken`，无刷新令牌时安全拒绝队列并执行 `logOut({ remote: false })`；
    - 请求拦截器将缺少 `accessToken` 或 `Number.isNaN(expires)` 视为过期；
    - 响应拦截器补齐 `401` 处理（排除白名单与已 `_retried` 请求）：触发单飞刷新后重试原请求，失败或二次 401 时静默登出。
  - 修正 `src/views/cms/article/form.vue`（Vditor 上传地址 `/api/admin/cms/file/upload` 或走 `handler` 复用 Axios）、`src/views/tool/file/index.vue`（改用 `http-request` 经 Axios 调用 `/admin/file/upload`）、`src/api/chat.ts`（过期预刷新与 401 刷新重试）。

### Batch 3 — `ArchForge` Starters（C2, H1–H8）
- **C2（Redisson 默认安全 Codec + 缓存同步 Topic 专用 Codec）**：
  - `RedissonAutoConfiguration` 显式调用 `config.setCodec(StringCodec.INSTANCE)`（杜绝默认 `Kryo5Codec` + `JavaSerializer`）。
  - `CacheSyncBroadcaster` 构造 `CacheInvalidationMessage` 专用无多态 `TypedJsonJackson3Codec`（或基于安全 Jackson 3 `JsonMapper` 的自定义非多态 `BaseCodec`），将 `key` 统一转为字符串或基本值传输，避免多态反序列化。
- **H1（`RequestLogResponseWrapper.getResponse()` 栈溢出）**：
  - 删除 `getResponse()` 覆写。
- **H2（请求/响应日志有界捕获 + 批量写入修复）**：
  - `RequestLogProperties` 新增 `maxCaptureBytes`（默认 `65536`）；
  - `RequestLogRequestWrapper` 仅对允许捕获的内容做有界读取（超限时截断标记而非全量入堆，保留原始流可读性或限制可捕获上限）；
  - `RequestLogResponseWrapper` 在超过 `maxCaptureBytes` 或非文本/JSON `Content-Type` 时停止向镜像缓冲写入，覆写 `write(byte[], int, int)` 及 `TeePrintWriter.write(char[], int, int)` 且移除逐字符 flush。
- **H3（`RedissonAutoConfiguration` SSL/ACL/Lettuce 对齐）**：
  - 读取 `spring.data.redis.ssl.enabled`（兼容旧 `spring.data.redis.ssl` 若显式配置，优先 `ssl.enabled` 与 `lettuce.isUseSsl()`）；
  - 读取 `spring.data.redis.username`（及 `lettuce.getStandaloneConfiguration()` 密码/用户名/DB）；
  - 补充 `@AutoConfiguration(after = DataRedisAutoConfiguration.class)` 与 `@ConditionalOnBean(RedisConnectionFactory.class)`。
- **H4（统一 `RedisTemplate<Object, Object>` 安全序列化）**：
  - 在 `archforge-redisson-starter` 提供 `@ConditionalOnMissingBean(name = "redisTemplate")` 的 `RedisTemplate<Object, Object>` 自动配置（`StringRedisSerializer` + `RedisJsonSerializers.safeJson(List.of())`），覆盖 `server-admin` 与 `server-web`，消除 `JdkSerializationRedisSerializer`。
- **H5（CRLF / TSV 日志注入防护）**：
  - 在 `RequestLogRecord.toString()` 中对全部字符串字段（含 query 参数键/值、`User-Agent`、`api`、`ip`、`clientVersion`、`requestId`）统一过滤 `\r`/`\n`/`\t` 及控制字符；`LoggingRequestLogSink` 改为 `log.info("{}", recordString)`。
- **H6（`CacheAutoConfiguration` 可选 Tier 与 Null 缓存对齐）**：
  - `cacheManager(...)` 改为注入 `ObjectProvider<CaffeineCacheManager>`、`ObjectProvider<RedisCacheManager>`、`ObjectProvider<CacheSyncBroadcaster>`，增加 `@ConditionalOnMissingBean(CacheManager.class)` 及 `redisCacheManager` 的 `@ConditionalOnBean(RedisConnectionFactory.class)`。
  - `CompositeCache.put(key, null)` 仅写入支持 null 的 L1（不向禁用 null 的 L2 写 `null`），避免 `IllegalArgumentException`。
- **H7（`DistributedLockAspect` 安全与并发加固）**：
  - 使用 `SimpleEvaluationContext.forReadOnlyDataBinding().build()` + `AopUtils.getMostSpecificMethod` + `#p0`/`#a0` 索引绑定（含边界保护）；
  - 支持模板表达式（如 `order:#{#id}` / `order:#{id}`）与标准 SpEL；解析失败或求值为空/blank 时 fail-fast 抛 `DistributedLockException`（仅纯字面量不含 `#` 时按静态锁名处理，绝不静默降级为原始表达式字符串）；
  - 捕获 `InterruptedException` 恢复中断标志并抛 `DistributedLockException`；
  - 切面添加 `@Order(Ordered.HIGHEST_PRECEDENCE + 100)` 确保先加锁后开事务、先提交后解锁；
  - `finally` 解锁隔离 `IllegalMonitorStateException`/`RedisException` 防覆盖业务异常；`DistributedLockService` 同步加固；拒绝 `RETURN_NULL` 用于基本返回类型。
- **H8（`TracingAutoConfiguration` 条件开关 + 上下文透传）**：
  - 添加 `@ConditionalOnProperty(prefix = "management.tracing", name = "enabled", havingValue = "true", matchIfMissing = true)` 与 `@AutoConfiguration(after = ObservationAutoConfiguration.class)`；
  - `openTelemetry` 声明 `destroyMethod = "close"`，配置 W3C `W3CTraceContextPropagator`；
  - `tracingObservationHandlerRegistrar` 改为依赖 `Tracer` + `@ConditionalOnBean({ObservationRegistry.class, Tracer.class})`；
  - `AsyncConfig.logTaskExecutor` 增加 MDC + OTel `Context.current()` `TaskDecorator`；`ServerMonitorService` 的 `StructuredTaskScope.fork` 包装 MDC + OTel 上下文快照与恢复。

### Batch 4 — `ArchForge` CMS（H9–H12）
- **H9（CMS 内容主动标签清洗 + C 端投稿默认状态/限流 + `server-web` 安全头）**：
  - 新增 `CmsContentSanitizer`：在保护 Markdown 代码块/引用语法前提下剥离 `<script>`/`<iframe>`/`<object>`/`<embed>`/`<svg>`/`<math>`/`<style>`/`<form>`/`<base>`/`<meta>`/`<link>`、标签内 `on*=` 事件与 `javascript:`/`vbscript:`/`data:text/html` 协议；在 `CmsArticleServiceImpl.create`/`update` 统一执行。
  - `WebCmsController.createArticle()` 增加 `@RateLimit`；默认状态按用户审批项决定（推荐：默认 `DRAFT` 并可由 `arch-forge.cms.web-auto-publish` 配置，同时 `GET /web/articles/{slug}` 允许登录作者查看本人草稿）。
  - 在 `archforge-server-web` 新增 `WebSecurityHeadersFilter`（`X-Content-Type-Options: nosniff`、`X-Frame-Options: DENY`、`Referrer-Policy: strict-origin-when-cross-origin`、`Content-Security-Policy: default-src 'none'; frame-ancestors 'none'`，不覆盖文件下载自定义 CSP）。
- **H10（文章状态 RBAC 与状态机加固）**：
  - 方案按用户审批决定（推荐：后台 `create` 强制 `DRAFT`、`update` 保持原状态不变，状态流转仅经 `/publish` 与 `/offline`；`CmsArticle.publish()` 支持 `DRAFT` 与 `OFFLINE` 转为 `PUBLISHED`；同步更新 `ArchForgeAdmin` 文章表单与列表发布按钮）。
- **H11（`CmsFileController` 接入 `FileUploadValidator`）**：
  - 复用 `FileUploadValidator.validateImage(file, appForgeConfig.getFileStorage())`（禁 SVG、验 MIME/大小/非空），限制单次最多 10 个文件，添加 `@RateLimit`，按配置写入 `storageType` 与 `creatorId`，归一化 `contentType`。
- **H12（管理端 CMS 分页钳制 + 消除 N+1 / 2N+1）**：
  - `BasePageRequest` 补齐非空默认与校验边界；`CmsArticleController.list()` / `CmsCategoryController.list()` 钳制 `pageSize` 至 `[1, 100]`、非空防御 `currentPage`；
  - `CmsArticleController.list()` 用 `CmsCategoryService.findAllByIds(...)` 一次批量加载分类；
  - `CmsArticleService` 新增 `countAllByCategory()`（单条 `GROUP BY category_id WHERE deleted = false`），替换 `CmsCategoryController` 的逐行 `pageAll(0, 1)`。

### Batch 5 — 契约同步、全量验证与归档
- 执行 `./gradlew generateOpenApi` 并按需同步双前端 `schema.d.ts`。
- 分别运行三仓全量门禁与测试（`./gradlew verify`、`ArchForgeWeb` & `ArchForgeAdmin` `lint + typecheck + test + build`）。
- 更新 `codeplans` 报告状态与交接文档，按仓干净提交并推送（仅在获批后执行）。
