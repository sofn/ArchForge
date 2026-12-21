-- Golden item（golden_item）菜单：幂等（按 permission 去重），不硬编码 menu_id
-- 模块感知 Flyway：版本号在本目录 db/migration/golden-item/ 内自增
INSERT INTO sys_menu (menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info,
                      status, creator_id, create_time, deleted)
SELECT 'Golden item', 2, 'GoldenItemManagement', 0, '/golden_item', 0, 'golden_item:manage',
       '{"title":"Golden item","icon":"ri:table-line","showParent":true,"rank":99}',
       1, 0, CURRENT_TIMESTAMP, 0
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE permission = 'golden_item:manage');

INSERT INTO sys_menu (menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info,
                      status, creator_id, create_time, deleted)
SELECT 'Golden item', 1, 'GoldenItem',
       (SELECT menu_id FROM sys_menu WHERE permission = 'golden_item:manage'),
       '/golden_item/index', 0, 'golden_item:list',
       '{"title":"Golden item"}', 1, 0, CURRENT_TIMESTAMP, 0
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE permission = 'golden_item:list');

INSERT INTO sys_menu (menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info,
                      status, creator_id, create_time, deleted)
SELECT '新增', 1, ' ',
       (SELECT menu_id FROM sys_menu WHERE permission = 'golden_item:list'),
       '', 1, 'golden_item:add',
       '{"title":"新增"}', 1, 0, CURRENT_TIMESTAMP, 0
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE permission = 'golden_item:add');

INSERT INTO sys_menu (menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info,
                      status, creator_id, create_time, deleted)
SELECT '编辑', 1, ' ',
       (SELECT menu_id FROM sys_menu WHERE permission = 'golden_item:list'),
       '', 1, 'golden_item:edit',
       '{"title":"编辑"}', 1, 0, CURRENT_TIMESTAMP, 0
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE permission = 'golden_item:edit');

INSERT INTO sys_menu (menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info,
                      status, creator_id, create_time, deleted)
SELECT '删除', 1, ' ',
       (SELECT menu_id FROM sys_menu WHERE permission = 'golden_item:list'),
       '', 1, 'golden_item:remove',
       '{"title":"删除"}', 1, 0, CURRENT_TIMESTAMP, 0
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE permission = 'golden_item:remove');

INSERT INTO sys_menu (menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info,
                      status, creator_id, create_time, deleted)
SELECT '导出', 1, ' ',
       (SELECT menu_id FROM sys_menu WHERE permission = 'golden_item:list'),
       '', 1, 'golden_item:export',
       '{"title":"导出"}', 1, 0, CURRENT_TIMESTAMP, 0
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE permission = 'golden_item:export');

INSERT INTO sys_menu (menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info,
                      status, creator_id, create_time, deleted)
SELECT '导入', 1, ' ',
       (SELECT menu_id FROM sys_menu WHERE permission = 'golden_item:list'),
       '', 1, 'golden_item:import',
       '{"title":"导入"}', 1, 0, CURRENT_TIMESTAMP, 0
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE permission = 'golden_item:import');

-- 绑定超级管理员角色（role_id=1），按精确权限列表绑定（避免 LIKE 中 '_' 通配误匹配）
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT 1, menu_id FROM sys_menu
WHERE permission IN ('golden_item:manage', 'golden_item:list', 'golden_item:add', 'golden_item:edit', 'golden_item:remove', 'golden_item:export', 'golden_item:import')
  AND NOT EXISTS (SELECT 1 FROM sys_role_menu rm
                  WHERE rm.role_id = 1 AND rm.menu_id = sys_menu.menu_id);
