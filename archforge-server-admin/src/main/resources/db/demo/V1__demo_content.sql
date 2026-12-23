-- Demo content for a first look (local development only; runs when arch-forge.flyway.demo-data=true).
-- Accounts (password: admin123, the same as the seeded admin):
--   demo.lead    研发部门, role "示例-部门主管": sees the tasks of 研发部门
--   demo.dev     研发部门, role "示例-成员":     sees only their own tasks
--   demo.market  市场部门, role "示例-成员":     sees only their own tasks
-- Every statement skips rows that already exist, so it is safe on a database that already has content.

-- 1. Two roles that differ only in data scope (4 = department and below, 5 = only self): tasks, plus the
--    dashboard so the first screen after login is not four 403s.
INSERT INTO sys_role (role_name, role_key, role_sort, data_scope, status, creator_id, create_time, remark, deleted)
SELECT v.role_name, v.role_key, v.role_sort, v.data_scope, 1, 1, NOW(), '演示数据', 0
FROM (VALUES ('示例-部门主管', 'demo-lead', 90, 4),
             ('示例-成员', 'demo-member', 91, 5)) AS v (role_name, role_key, role_sort, data_scope)
WHERE NOT EXISTS (SELECT 1 FROM sys_role r WHERE r.role_key = v.role_key);

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id
FROM sys_role r
         JOIN sys_menu m ON (m.permission LIKE 'task:%' OR m.permission = 'dashboard:view') AND m.deleted = 0
WHERE r.role_key IN ('demo-lead', 'demo-member')
ON CONFLICT DO NOTHING;

-- 2. Three accounts in the two seeded departments (101 研发部门, 102 市场部门).
INSERT INTO sys_user (role_id, dept_id, username, nickname, user_type, email, phone_number, sex, avatar, password, status,
                      is_admin, creator_id, create_time, remark, deleted)
SELECT r.role_id, v.dept_id, v.username, v.nickname, 0, v.username || '@demo.archforge.local', '', 0, '',
       (SELECT password FROM sys_user WHERE user_id = 1), 1, 0, 1, NOW(), '演示数据', 0
FROM (VALUES ('demo.lead', '研发主管', 101, 'demo-lead'),
             ('demo.dev', '研发小王', 101, 'demo-member'),
             ('demo.market', '市场小李', 102, 'demo-member')) AS v (username, nickname, dept_id, role_key)
         JOIN sys_role r ON r.role_key = v.role_key AND r.deleted = 0
WHERE NOT EXISTS (SELECT 1 FROM sys_user u WHERE u.username = v.username);

-- 3. Tasks in every state, spread over both departments and the last week.
INSERT INTO task (title, description, uid, dept_id, status, creator_id, create_time, deleted)
SELECT v.title, v.description, u.user_id, u.dept_id, v.status, 1, NOW() - make_interval(days => v.days_ago), 0
FROM (VALUES ('梳理本周迭代目标', '和产品确认范围', 'demo.lead', 'COMPLETED', 6),
             ('评审任务模块的数据权限', '部门主管只看本部门', 'demo.lead', 'IN_PROGRESS', 2),
             ('给任务列表补集成测试', '权限、校验、状态机、数据范围', 'demo.dev', 'IN_PROGRESS', 4),
             ('修复标题搜索的通配符问题', '搜索 % 不应匹配全部', 'demo.dev', 'COMPLETED', 5),
             ('升级依赖并跑一遍 verify', NULL, 'demo.dev', 'CREATED', 1),
             ('调研定时发布的调度方案', 'db-scheduler 集群下只跑一次', 'demo.dev', 'CANCELLED', 3),
             ('整理三篇入门文章', '发到 CMS，走审核流程', 'demo.market', 'IN_PROGRESS', 3),
             ('准备下周的分享材料', NULL, 'demo.market', 'CREATED', 0),
             ('回访两位试用用户', '收集对管理后台的反馈', 'demo.market', 'COMPLETED', 4),
             ('更新官网上的功能列表', NULL, 'demo.market', 'CREATED', 1)) AS v (title, description, username, status, days_ago)
         JOIN sys_user u ON u.username = v.username AND u.deleted = 0
WHERE NOT EXISTS (SELECT 1 FROM task t WHERE t.title = v.title AND t.deleted = 0);

-- 4. Two categories and articles in every state. The published ones are the project introducing itself.
INSERT INTO cms_category (name, slug, sort_order, status, creator_id, create_time, deleted)
SELECT v.name, v.slug, v.sort_order, 1, 1, NOW() - INTERVAL '7 days', 0
FROM (VALUES ('ArchForge 入门', 'getting-started', 1),
             ('工程实践', 'engineering', 2)) AS v (name, slug, sort_order)
WHERE NOT EXISTS (SELECT 1 FROM cms_category c WHERE c.slug = v.slug AND c.deleted = 0);

INSERT INTO cms_article (category_id, title, slug, summary, content, author_id, status, publish_time, reject_reason,
                         scheduled_publish_time, creator_id, create_time, deleted)
SELECT c.id, v.title, v.slug, v.summary, v.content, u.user_id, v.status,
       CASE WHEN v.status = 'PUBLISHED' THEN NOW() - make_interval(days => v.days_ago) END,
       v.reject_reason,
       CASE WHEN v.scheduled THEN NOW() + INTERVAL '1 day' END,
       u.user_id, NOW() - make_interval(days => v.days_ago), 0
FROM (VALUES
          ('getting-started', 'ArchForge 是什么', 'what-is-archforge', '两个应用、一份契约、一套门禁。',
           E'## 一句话\n\nArchForge 是一个可以直接开工的后端底座：管理端和 C 端两个应用共用一套模块，接口契约由代码生成并在 CI 里比对。\n\n## 你现在看到的\n\n- 这篇文章来自 `cms` 示例：C 端投稿，管理端审核后发布。\n- 管理后台的“任务管理”来自 `task` 示例：它是新业务模块可以照抄的样板。\n',
           'demo.lead', 'PUBLISHED', 6, NULL, FALSE),
          ('getting-started', '五分钟跑起来', 'quick-start', '一条命令起依赖，两条命令起应用。',
           E'## 步骤\n\n1. `./archforge up` 启动 PostgreSQL 和 Redis。\n2. `./gradlew :archforge-server-admin:bootRun` 启动管理端接口。\n3. 在 ArchForgeAdmin 里 `pnpm dev`，用 `admin / admin123` 登录。\n\n演示账号 `demo.lead`、`demo.dev`、`demo.market` 的密码相同，登录后对比三个人看到的任务列表。\n',
           'demo.lead', 'PUBLISHED', 5, NULL, FALSE),
          ('engineering', '怎么加一个业务模块', 'add-a-business-module', '照着 task 模块写：查询、权限、数据范围、日志、并发、测试。',
           E'## 三条路\n\n- 只有增删改查：写一份元表格定义，不写代码。\n- 有业务规则：生成骨架，再把规则写进实体的方法里。\n- 没有自己的表：照抄 `archforge-module-task`。\n\n## task 模块里有什么\n\n状态机在实体上，列表走声明式查询，读写都过数据权限，写操作有操作日志，修改带版本号。\n',
           'demo.dev', 'PUBLISHED', 3, NULL, FALSE),
          ('engineering', '一篇文章从投稿到上线', 'article-lifecycle', '草稿、退回、定时发布、下线。',
           E'## 流程\n\n1. 作者在 C 端投稿，文章是草稿。\n2. 管理员通过，或者写明原因退回；作者改完会重新进入待审核。\n3. 管理员也可以定一个时间，到点由定时任务发布。\n4. 发布后 C 端可见；下线后不可见。\n',
           'demo.market', 'PUBLISHED', 1, NULL, FALSE),
          ('engineering', '数据权限是怎么生效的', 'how-data-scope-works', '等待审核的一篇草稿。',
           E'## 草稿\n\n这篇文章还没有发布。在管理后台的文章列表里可以通过、退回或者定时发布它。\n',
           'demo.dev', 'DRAFT', 1, NULL, FALSE),
          ('engineering', '我们为什么不用微服务', 'why-not-microservices', '被退回的一篇，作者能看到原因。',
           E'## 观点\n\n这里应该有论据。\n',
           'demo.market', 'REJECTED', 2, '论据太少：请补充至少两个具体场景。', FALSE),
          ('getting-started', '下一个版本的计划', 'next-release-plan', '明天自动发布。',
           E'## 预告\n\n这篇文章设置了定时发布，到点后由 `cms-publish-due` 任务发布。\n',
           'demo.lead', 'DRAFT', 0, NULL, TRUE)
     ) AS v (category_slug, title, slug, summary, content, username, status, days_ago, reject_reason, scheduled)
         JOIN cms_category c ON c.slug = v.category_slug AND c.deleted = 0
         JOIN sys_user u ON u.username = v.username AND u.deleted = 0
WHERE NOT EXISTS (SELECT 1 FROM cms_article a WHERE a.slug = v.slug AND a.deleted = 0);
