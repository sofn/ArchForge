-- task/V2: 任务管理菜单与按钮权限（archforge-module-task 自持）。
-- V25 曾移除旧示例菜单（example:task:*），但 archforge-module-task 仍默认装配在 server-admin 中，
-- 且 TaskController 校验 task:list / add / edit / remove / start / complete / cancel。
-- 幂等写入，确保非超管角色也可以按需勾选任务管理权限。
DO $$
DECLARE
    task_menu_id BIGINT;
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.tables
        WHERE table_schema = 'public' AND table_name = 'sys_menu'
    ) THEN
        RETURN;
    END IF;

    PERFORM setval('sys_menu_menu_id_seq', (SELECT COALESCE(MAX(menu_id), 0) FROM sys_menu));

    SELECT menu_id INTO task_menu_id
    FROM sys_menu
    WHERE permission = 'task:list' AND deleted = 0
    LIMIT 1;

    IF task_menu_id IS NULL THEN
        INSERT INTO sys_menu (menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info,
                              status, remark, creator_id, create_time, updater_id, update_time, deleted)
        VALUES ('任务管理', 1, 'ExampleTask', 0, '/example/task/index', 0, 'task:list',
                '{"title":"任务管理","icon":"ep:list","showParent":true,"rank":4}',
                1, '任务管理菜单', 1, NOW(), 1, NOW(), 0)
        RETURNING menu_id INTO task_menu_id;
    END IF;

    INSERT INTO sys_menu (menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info,
                          status, remark, creator_id, create_time, updater_id, update_time, deleted)
    SELECT b.menu_name, 0, ' ', task_menu_id, '', 1, b.permission, '{"title":"' || b.menu_name || '"}',
           1, '', 1, NOW(), 1, NOW(), 0
    FROM (VALUES
              ('任务新增', 'task:add'),
              ('任务修改', 'task:edit'),
              ('任务删除', 'task:remove'),
              ('任务开始', 'task:start'),
              ('任务完成', 'task:complete'),
              ('任务取消', 'task:cancel')
         ) AS b (menu_name, permission)
    WHERE NOT EXISTS (
        SELECT 1 FROM sys_menu m
        WHERE m.parent_id = task_menu_id AND m.permission = b.permission AND m.deleted = 0
    );

    IF EXISTS (
        SELECT 1 FROM information_schema.tables
        WHERE table_schema = 'public' AND table_name = 'sys_role_menu'
    ) THEN
        INSERT INTO sys_role_menu (role_id, menu_id)
        SELECT 1, m.menu_id
        FROM sys_menu m
        WHERE m.deleted = 0
          AND (m.menu_id = task_menu_id OR m.parent_id = task_menu_id)
        ON CONFLICT DO NOTHING;
    END IF;
END $$;
