package com.lesofn.archforge.server.admin.dto.request;

import lombok.Data;

/**
 * 元表格代码生成请求。
 */
@Data
@SuppressWarnings("NullAway.Init")
public class MetaTableGenerateRequest {

    /** 后端输出目录，相对项目根目录，默认 example/<tableCode> */
    private String backendDir;

    /** 前端输出目录，相对项目根目录，默认 src/views/<tableCode> */
    private String frontendDir;

    /** 接口基础路径，默认 /admin/<tableCode 的 kebab 形式> */
    private String basePath;

    /** 更新已存在的生成模块：只改写自上次生成后未被改动的文件，其余跳过；不会删除任何文件 */
    private Boolean overwrite = false;
}
