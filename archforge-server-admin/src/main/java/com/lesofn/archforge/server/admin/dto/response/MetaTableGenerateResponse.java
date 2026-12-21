package com.lesofn.archforge.server.admin.dto.response;

import java.util.List;
import lombok.Data;
import org.jspecify.annotations.Nullable;

/**
 * 元表格代码生成响应。
 */
@Data
@SuppressWarnings("NullAway.Init")
public class MetaTableGenerateResponse {

    /** 后端生成目录绝对路径 */
    private @Nullable String backendDir;

    /** 前端生成目录绝对路径 */
    private @Nullable String frontendDir;

    /** 生成文件数量 */
    private int files;

    /** 被跳过的文件（自上次生成后被修改、删除或为已存在的迁移文件），相对工作区根目录 */
    private List<String> skippedFiles = List.of();
}
