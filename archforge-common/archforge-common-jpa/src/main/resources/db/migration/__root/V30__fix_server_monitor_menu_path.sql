-- V30: 修正服务监控菜单 path（V4 漏修了 menu_id=15，导致前端找不到 src/views/monitor/server/index.vue 而白屏）
UPDATE sys_menu
SET path = '/monitor/server/index'
WHERE menu_id = 15
  AND path = '/system/monitor/server/index';
