# Tasks: 扩展模块与双前端 Critical + High 修复

## Batch 0 — 归档与立项
- [x] T0.1 归档完整只读审计报告至 `codeplans/ArchForge/report/2026-12-21-cms-starters-frontend-audit.md`
- [x] T0.2 起草 `.agents/changes/2026-12-21-cms-starters-frontend-crit-high/{spec,tasks,execution-log}.md`

## Batch 1 — `ArchForgeWeb`（C1, H13, H14）
- [x] T1.1 修复 C1：移除 `/api/proxy/[...path]/route.ts` 全局 `refreshInFlight`/`rotated`，改为按 `refreshToken` 哈希单飞刷新并返回请求局部 `TokenBundle`
- [x] T1.2 修复 H13：实现代理路径严格归一化（`lib/http/proxy-path.ts`）、`web/` 前缀白名单、黑名单防绕过、非法编码 400、同源校验与 `redirect: "manual"`
- [x] T1.3 修复 H14：新增 `resolveSafeTokenHeaderName()` 限制 `tokenName` 仅允许白名单头名并覆盖 `proxy` / `logout` / `auth-cookies` / `server.ts`
- [x] T1.4 补充 Vitest 单测覆盖跨用户并发刷新隔离、路径穿越/黑名单绕过、头注入与单飞复用，跑通 `ArchForgeWeb` 全套门禁

## Batch 2 — `ArchForgeAdmin`（H15, H16, H17, H18）
- [x] T2.1 修复 H15：`useRenderIcon` 原始 SVG 接入严格 `DOMParser` 白名单净化器（`sanitizeSvg.ts`）并补单测
- [x] T2.2 修复 H16：移除 4 处 `ElMessageBox.confirm` 的 `dangerouslyUseHTMLString: true`，改用安全 `h()` VNode
- [x] T2.3 修复 H17：`src/layout/frame.vue` 校验 `frameSrc` 协议（`frameSrc.ts`，仅 `http:`/`https:`）并增加 `sandbox` 与 `referrerpolicy="no-referrer"`
- [x] T2.4 修复 H18：补齐 Axios 401 响应单飞刷新与防环、消除刷新死锁、`getToken` JSON 容错、修正上传地址 `/admin/...` 与 `chat.ts` 刷新逻辑
- [x] T2.5 同步 H10 前端适配（移除文章表单状态单选、列表 `OFFLINE` 行显示发布按钮并补 `v-perms`），跑通 `ArchForgeAdmin` 全套门禁

## Batch 3 — `ArchForge` Starters（C2, H1–H8）
- [x] T3.1 修复 C2 + H3 + H4：`RedissonAutoConfiguration` 显式设置 `StringCodec.INSTANCE`、修正 `spring.data.redis.ssl.enabled`/ACL/Lettuce 同步、新增 `SafeRedisTemplateAutoConfiguration` 覆盖双端消除 `JdkSerializationRedisSerializer`；`CacheSyncBroadcaster` 绑定 `TypedJsonJackson3Codec`
- [x] T3.2 修复 H1 + H2 + H5：`RequestLogResponseWrapper` 移除 `getResponse()`、有界捕获与批量写入修复、`RequestLogRequestWrapper` 有界预读 + `SequenceInputStream`、`RequestLogRecord` 全字段 CRLF/TSV 控制字符清洗
- [x] T3.3 修复 H6：`CacheAutoConfiguration` 改用 `ObjectProvider` 可选注入，修复 `CompositeCache.put(key, null)` 驱逐 L2 避免 `IllegalArgumentException`
- [x] T3.4 修复 H7：`DistributedLockAspect` + `DistributedLockService`（`SimpleEvaluationContext` + 只读 Map 访问器、fail-fast SpEL、`InterruptedException` 恢复中断、`@Order(HIGHEST_PRECEDENCE + 100)`、unlock 异常隔离、拒绝基本类型 `RETURN_NULL`）
- [x] T3.5 修复 H8：`TracingAutoConfiguration` 条件开关、`Tracer` 依赖、`destroyMethod = "close"`、W3C 传播、以及 `AsyncConfig`/`ServerMonitorService` OTel+MDC 透传
- [x] T3.6 为 C2 与 H1–H8 补充回归测试并跑通全部 starter 模块测试与静态分析

## Batch 4 — `ArchForge` CMS（H9–H12）
- [x] T4.1 修复 H9：新增 `CmsContentSanitizer`、`WebCmsController.createArticle` 默认 `DRAFT`（支持 `arch-forge.cms.web-auto-publish` 与作者自预览）与 `@RateLimit`、`server-web` `WebSecurityHeadersFilter`
- [x] T4.2 修复 H10：移除管理端 `create`/`update` DTO `status` 字段并收口状态流转至 `/publish` 与 `/offline`，允许 `CmsArticle.publish()` 从 `OFFLINE` 重新发布
- [x] T4.3 修复 H11：`CmsFileController` 统一接入 `FileUploadValidator.validateImage`（禁 SVG）、批量上限 10、`@RateLimit`、真实 `storageType`/`creatorId` 与规范 MIME
- [x] T4.4 修复 H12：管理端 CMS 分页钳制、分类 `findAllByIds` 批量加载与单次 `GROUP BY` 计数查询（`countAllByCategory`）
- [x] T4.5 补充 CMS 单元与集成回归测试

## Batch 5 — 全量验证、契约同步与收尾
- [x] T5.1 `./gradlew generateOpenApi` + 同步 `ArchForgeAdmin` & `ArchForgeWeb` `schema.d.ts`
- [x] T5.2 全量验证：`ArchForge` `./gradlew verify` + `ArchForgeWeb` / `ArchForgeAdmin` 全套门禁
- [x] T5.3 按仓提交、更新 `codeplans` 状态并推送远端
