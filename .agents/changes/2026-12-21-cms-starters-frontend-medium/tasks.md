# Tasks: 扩展模块与双前端 Medium 项系统治理（M1–M18）

## Batch 0 — 立项
- [x] T0.1 起草 `.agents/changes/2026-12-21-cms-starters-frontend-medium/{spec,tasks,execution-log}.md`

## Batch 1 — `ArchForgeWeb`（M12–M15）
- [x] T1.1 修复 M12：`GET /api/auth/logout` 严格校验控制字符与同源 `URL.origin` 防止开放重定向
- [x] T1.2 修复 M13：新增 `origin-check.ts` 保护 BFF 写路由，收敛 `GET /api/auth/logout` 仅清本地 Cookie
- [x] T1.3 修复 M14：`rate-limit.ts` 修复 `clientIp`（不盲信最左 `X-Forwarded-For`）与 `buckets` 硬上界淘汰
- [x] T1.4 修复 M15：新增 `GET /api/auth/refresh` 供 `UserLayout` 在有 `refreshToken` 时无感续期，`AuthProvider` 仅 401 登出
- [x] T1.5 补充 Vitest 单测并跑通 `ArchForgeWeb` 全套门禁

## Batch 2 — `ArchForgeAdmin`（M16–M18）
- [x] T2.1 修复 M16：`isRemembered=false` 时将 `user-info`（含 `refreshToken`）存入 `sessionStorage` 而非 `localStorage`
- [x] T2.2 修复 M17：`logOut()` 清理 `avatar`/`nickname`/`async-routes`，`clearAllCachePage()` 清 `flatteningRoutes`，`isOneOfArray` fail-closed，`initRouter()` 补 `.catch()`
- [x] T2.3 修复 M18：`print.ts` 改 `textContent` + 安全 DOM 注入替代 `doc.write`，`ReSeamlessScroll` 净化克隆 HTML
- [x] T2.4 补充 Vitest 单测并跑通 `ArchForgeAdmin` 全套门禁

## Batch 3 — `ArchForge` Starters & Infrastructure（M8–M11）
- [x] T3.1 修复 M8：`CompositeCache` 事务 `afterCommit` 同步、`CacheSyncBroadcaster` 禁动态建缓存 + `@PreDestroy` 反注册、`CompositeCacheManager` 缓存实例、key 前缀与 TTL 抖动
- [x] T3.2 修复 M9：`RequestLogProperties` 默认关闭载荷与扩充脱敏词、`maskJson` 支持数组/对象与 `\uXXXX`、`maskForm` 支持 `[]%`、停止包装 form/xml 流（`application-dev.yaml` 显式开启）
- [x] T3.3 修复 M10：`RequestLogFilter.realIp()` 支持 CIDR 与合法 IP 校验
- [x] T3.4 修复 M11：`infrastructure.RequestLogFilter` 归一化 `http.method`、修复静态扩展名匹配与 `log.error` 占位符、`/error` 复用 `requestId`
- [x] T3.5 补充回归单测并跑通全部 starters + infrastructure 测试与静态检查

## Batch 4 — `ArchForge` CMS（M1–M7）
- [x] T4.1 修复 M1 + M4 + M6：新增 `cms/V2__cms_indexes_and_constraints.sql`（部分唯一索引、二级索引、`version` 列）、实体 `@Version`、统一软删与 `deleted=false` 过滤、单次 slug 检查 + 并发冲突转 `SLUG_EXISTS`、`LIKE` 转义
- [x] T4.2 修复 M2 + M3：`SysFileService.existingPublicIds`、C 端 `coverImageFileId` 校验与公开封面过滤、公开文章查询与 C 端投稿隔离隐藏分类（`status=0`）
- [x] T4.3 修复 M5 + M7：补齐 CMS DTO `@Size`/`@Pattern`/状态范围、slug 截断 + 随机后缀、`toStatus` 400、补齐 prod/staging `arch-forge.web.public-url` 与 `docker-compose.prod.yml` `backend-web` `WEB_PUBLIC_URL`
- [x] T4.4 补充 CMS 单元与集成回归测试

## Batch 5 — 全量验证、契约同步与归档
- [x] T5.1 `./gradlew generateOpenApi` + 同步双前端 `schema.d.ts`
- [x] T5.2 运行三仓全量门禁（`./gradlew verify` + 双前端 `test/lint/typecheck/build`）
- [x] T5.3 按仓提交、更新 `codeplans` 状态并推送远端
