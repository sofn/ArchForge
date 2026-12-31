-- V33: meta-table review hardening
-- 1) search_type 默认 'EXACT' 会让字符串类型回退 LIKE 的逻辑永远不可达；去掉列默认值后未显式指定时为 NULL，由代码按字段类型回退
-- 2) 纳管已有物理表（table_prefix = ''）默认只读，write_enabled = 1 才允许通用数据接口写入
-- 3) 字段级服务端隐藏 is_hidden：不在通用查询/导出返回，且不可筛选、排序或写入

ALTER TABLE sys_meta_table_column ALTER COLUMN search_type DROP DEFAULT;

ALTER TABLE sys_meta_table
    ADD COLUMN IF NOT EXISTS write_enabled INT NOT NULL DEFAULT 0;

ALTER TABLE sys_meta_table_column
    ADD COLUMN IF NOT EXISTS is_hidden INT NOT NULL DEFAULT 0;

COMMENT ON COLUMN sys_meta_table.write_enabled IS '纳管表是否允许通过元表格通用接口写入：1=允许，0=只读（默认）';
COMMENT ON COLUMN sys_meta_table_column.is_hidden IS '字段值是否对通用数据接口隐藏：1=隐藏，0=可见';
