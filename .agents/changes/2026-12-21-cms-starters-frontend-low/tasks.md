# Tasks: 扩展模块与双前端 Low 项收尾清理（L1–L8）

- [x] T0 立项并编写 spec/tasks/execution-log
- [x] T1 清理 L6 + L7（`ArchForgeWeb`：`/api/revalidate` 头鉴权+常量时间比较、`next.config.ts` HSTS、`write/page.tsx` 去 SVG、`profile/page.tsx` 上传校验）
- [x] T2 清理 L8（`ArchForgeAdmin`：外链 `rel="noopener noreferrer"`、清空演示 `amapKey`）
- [x] T3 清理 L4 + L5（`ArchForge` starters：`RedisJsonSerializers` 空/宽泛前缀拒绝、`@ConditionalOnMissingBean`、`LockType` key 隔离）
- [x] T4 清理 L1 + L2 + L3（`ArchForge` CMS：`listVisible` Top200 上限、JSpecify 注解、`CmsArticleStatus.code`、写接口 `@Log` 与 `creatorId`/`updaterId`、`data-admin-cms.sql` `menu_type=1`）
- [x] T5 全量三仓门禁验证 + `./gradlew generateOpenApi`（0 diff）+ 归档并推送
