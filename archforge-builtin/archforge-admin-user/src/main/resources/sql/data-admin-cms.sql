-- 默认博客目录
INSERT INTO cms_category (name, slug, sort_order, status, creator_id, create_time, updater_id, update_time, deleted)
VALUES ('Tech', 'tech', 0, 1, 0, CURRENT_TIMESTAMP, null, null, 0)
ON CONFLICT (slug) DO NOTHING;

-- CMS管理（目录）
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted)
VALUES (111, 'CMS管理', 2, 'CmsManagement', 0, '/cms', 0, 'cms:manage', '{"title":"CMS管理","icon":"ri:article-line","showParent":true,"rank":4}', 1, '', 0, CURRENT_TIMESTAMP, null, null, 0)
ON CONFLICT (menu_id) DO NOTHING;

-- 目录管理
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted)
VALUES (112, '目录管理', 1, 'CmsCategory', 111, '/cms/category/index', 0, 'cms:category:list', '{"title":"目录管理"}', 1, '', 0, CURRENT_TIMESTAMP, null, null, 0)
ON CONFLICT (menu_id) DO NOTHING;

-- 内容管理
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted)
VALUES (113, '内容管理', 1, 'CmsArticle', 111, '/cms/article/index', 0, 'cms:article:list', '{"title":"内容管理"}', 1, '', 0, CURRENT_TIMESTAMP, null, null, 0)
ON CONFLICT (menu_id) DO NOTHING;

-- 按钮权限（menu_type=1 对齐 V18 契约：1=PAGE/BUTTON）
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted)
VALUES (114, '新增目录', 1, ' ', 112, '', 1, 'cms:category:add', '{"title":"新增目录"}', 1, '', 0, CURRENT_TIMESTAMP, null, null, 0)
ON CONFLICT (menu_id) DO NOTHING;
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted)
VALUES (115, '编辑目录', 1, ' ', 112, '', 1, 'cms:category:edit', '{"title":"编辑目录"}', 1, '', 0, CURRENT_TIMESTAMP, null, null, 0)
ON CONFLICT (menu_id) DO NOTHING;
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted)
VALUES (116, '删除目录', 1, ' ', 112, '', 1, 'cms:category:remove', '{"title":"删除目录"}', 1, '', 0, CURRENT_TIMESTAMP, null, null, 0)
ON CONFLICT (menu_id) DO NOTHING;

INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted)
VALUES (117, '新增文章', 1, ' ', 113, '', 1, 'cms:article:add', '{"title":"新增文章"}', 1, '', 0, CURRENT_TIMESTAMP, null, null, 0)
ON CONFLICT (menu_id) DO NOTHING;
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted)
VALUES (118, '编辑文章', 1, ' ', 113, '', 1, 'cms:article:edit', '{"title":"编辑文章"}', 1, '', 0, CURRENT_TIMESTAMP, null, null, 0)
ON CONFLICT (menu_id) DO NOTHING;
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted)
VALUES (119, '删除文章', 1, ' ', 113, '', 1, 'cms:article:remove', '{"title":"删除文章"}', 1, '', 0, CURRENT_TIMESTAMP, null, null, 0)
ON CONFLICT (menu_id) DO NOTHING;
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted)
VALUES (120, '发布文章', 1, ' ', 113, '', 1, 'cms:article:publish', '{"title":"发布文章"}', 1, '', 0, CURRENT_TIMESTAMP, null, null, 0)
ON CONFLICT (menu_id) DO NOTHING;
INSERT INTO sys_menu (menu_id, menu_name, menu_type, router_name, parent_id, path, is_button, permission, meta_info, status, remark, creator_id, create_time, updater_id, update_time, deleted)
VALUES (121, '下线文章', 1, ' ', 113, '', 1, 'cms:article:offline', '{"title":"下线文章"}', 1, '', 0, CURRENT_TIMESTAMP, null, null, 0)
ON CONFLICT (menu_id) DO NOTHING;

-- 将博客菜单赋给普通角色（role_id=2）
INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, 111) ON CONFLICT DO NOTHING;
INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, 112) ON CONFLICT DO NOTHING;
INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, 113) ON CONFLICT DO NOTHING;
INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, 114) ON CONFLICT DO NOTHING;
INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, 115) ON CONFLICT DO NOTHING;
INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, 116) ON CONFLICT DO NOTHING;
INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, 117) ON CONFLICT DO NOTHING;
INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, 118) ON CONFLICT DO NOTHING;
INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, 119) ON CONFLICT DO NOTHING;
INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, 120) ON CONFLICT DO NOTHING;
INSERT INTO sys_role_menu (role_id, menu_id) VALUES (2, 121) ON CONFLICT DO NOTHING;
