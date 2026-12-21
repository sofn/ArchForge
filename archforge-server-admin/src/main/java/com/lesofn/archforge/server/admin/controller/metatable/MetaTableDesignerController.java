package com.lesofn.archforge.server.admin.controller.metatable;

import com.lesofn.archforge.infrastructure.annotation.Log;
import com.lesofn.archforge.infrastructure.auth.LoginContext;
import com.lesofn.archforge.meta.table.api.codegen.CodeGenOptions;
import com.lesofn.archforge.meta.table.api.codegen.GeneratedResult;
import com.lesofn.archforge.meta.table.api.codegen.MetaTableCodeGenerator;
import com.lesofn.archforge.meta.table.api.domain.MetaColumn;
import com.lesofn.archforge.meta.table.api.domain.MetaTable;
import com.lesofn.archforge.meta.table.api.domain.MetaTableMigration;
import com.lesofn.archforge.meta.table.api.dto.ImportableTableInfo;
import com.lesofn.archforge.meta.table.api.dto.SchemaPreview;
import com.lesofn.archforge.meta.table.api.dto.TableImportPreview;
import com.lesofn.archforge.meta.table.api.errors.MetaTableErrorCode;
import com.lesofn.archforge.meta.table.api.errors.MetaTableException;
import com.lesofn.archforge.meta.table.api.service.MetaTableAdminService;
import com.lesofn.archforge.meta.table.api.service.MetaTableImportService;
import com.lesofn.archforge.meta.table.api.service.MetaTableMigrationExporter;
import com.lesofn.archforge.meta.table.api.service.MetaTableMigrationService;
import com.lesofn.archforge.server.admin.config.CodeGenWorkspaceResolver;
import com.lesofn.archforge.server.admin.dto.AdminPageResponse;
import com.lesofn.archforge.server.admin.dto.MetaTableResponse;
import com.lesofn.archforge.server.admin.dto.request.MetaTableCreateRequest;
import com.lesofn.archforge.server.admin.dto.request.MetaTableGenerateRequest;
import com.lesofn.archforge.server.admin.dto.request.MetaTableImportRequest;
import com.lesofn.archforge.server.admin.dto.request.MetaTableListRequest;
import com.lesofn.archforge.server.admin.dto.request.MetaTableUpdateRequest;
import com.lesofn.archforge.server.admin.dto.response.MetaTableGenerateResponse;
import com.lesofn.archforge.user.api.domain.SysUser;
import com.lesofn.archforge.user.api.service.SysUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckPermission;
import com.lesofn.archforge.infrastructure.auth.stp.StpAdminUtil;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 元表格设计期接口（schema 管理 / 导入 / 代码生成 / 迁移导出）。
 *
 * <p>
 * 仅当 {@code arch-forge.designer.enabled=true} 时装配——生产环境默认关闭，设计工具不暴露
 * HTTP 面（P0-K）。运行期数据 CRUD 端点见 {@link MetaTableController}。表以 {@code tableCode}
 * 寻址（P3-4-3 F3），DB 自增 id 仅在服务层内部使用。
 */
@Tag(name = "元表格设计器")
@SaCheckLogin(type = StpAdminUtil.TYPE)
@RestController
@RequiredArgsConstructor
@RequestMapping("/admin/meta-table")
@ConditionalOnProperty(name = "arch-forge.designer.enabled", havingValue = "true")
public class MetaTableDesignerController {

    private final MetaTableAdminService metaTableAdminService;
    private final MetaTableCodeGenerator metaTableCodeGenerator;
    private final CodeGenWorkspaceResolver codeGenWorkspaceResolver;
    private final MetaTableMigrationService metaTableMigrationService;
    private final MetaTableImportService metaTableImportService;
    private final MetaTableMigrationExporter metaTableMigrationExporter;
    private final SysUserService sysUserService;

    @Operation(summary = "获取元表格列表")
    @SaCheckPermission(value = "meta-table:list", type = StpAdminUtil.TYPE)
    @PostMapping
    public AdminPageResponse<MetaTableResponse> list(@RequestBody MetaTableListRequest request) {
        int currentPage = request.getCurrentPage() != null && request.getCurrentPage() > 0
                ? request.getCurrentPage()
                : 1;
        int pageSize = request.getPageSize() != null && request.getPageSize() > 0
                ? request.getPageSize()
                : 10;
        Pageable pageable = PageRequest.of(currentPage - 1, pageSize);
        Page<MetaTable> page = metaTableAdminService.list(request.getKeyword(), pageable);
        Map<Long, String> userNameMap = buildUserNameMap(page.getContent());
        List<MetaTableResponse> list = page.getContent().stream()
                .map(table -> {
                    MetaTableResponse response = MetaTableResponse.of(table);
                    response.setCreatorName(userNameMap.getOrDefault(table.getCreatorId(), ""));
                    response.setUpdaterName(userNameMap.getOrDefault(table.getUpdaterId(), ""));
                    return response;
                })
                .toList();
        return AdminPageResponse.of(list, page.getTotalElements(), pageSize, currentPage);
    }

    private Map<Long, String> buildUserNameMap(List<MetaTable> tables) {
        Set<Long> userIds = tables.stream()
                .flatMap(t -> java.util.stream.Stream.of(t.getCreatorId(), t.getUpdaterId()))
                .filter(id -> id != null)
                .collect(Collectors.toSet());
        return userIds.stream()
                .collect(Collectors.toMap(
                        id -> id,
                        id -> resolveUserName(id)));
    }

    private String resolveUserName(Long userId) {
        Optional<SysUser> user = sysUserService.findById(userId);
        return user.map(u -> u.getNickname() != null && !u.getNickname().isEmpty() ? u.getNickname() : u.getUsername())
                .orElse("");
    }

    @Operation(summary = "获取元表格详情")
    @SaCheckPermission(value = "meta-table:list", type = StpAdminUtil.TYPE)
    @GetMapping("/{tableCode}")
    public MetaTableResponse detail(@PathVariable String tableCode) {
        MetaTable table = metaTableAdminService.findByCode(tableCode);
        List<MetaColumn> columns = metaTableAdminService.findColumns(idOf(table));
        return MetaTableResponse.of(table, columns);
    }

    @Log
    @Operation(summary = "创建元表格")
    @SaCheckPermission(value = "meta-table:add", type = StpAdminUtil.TYPE)
    @PostMapping("/create")
    public Long create(@RequestBody @Valid MetaTableCreateRequest request) {
        MetaTable table = request.toTable();
        table.setCreatorId(LoginContext.getAdminUserId());
        List<MetaColumn> columns = request.toColumns();
        for (MetaColumn column : columns) {
            column.setCreatorId(LoginContext.getAdminUserId());
        }
        return metaTableAdminService.create(table, columns);
    }

    @Log
    @Operation(summary = "更新元表格（结构变更，columns 必填；仅改元信息用 PATCH）")
    @SaCheckPermission(value = "meta-table:edit", type = StpAdminUtil.TYPE)
    @PutMapping("/{tableCode}")
    public Boolean update(@PathVariable String tableCode, @RequestBody @Valid MetaTableUpdateRequest request) {
        MetaTable table = request.toTable();
        table.setUpdaterId(LoginContext.getAdminUserId());
        List<MetaColumn> columns = request.toColumns();
        if (columns == null || columns.isEmpty()) {
            throw new MetaTableException(MetaTableErrorCode.META_TABLE_COLUMNS_REQUIRED);
        }
        metaTableAdminService.update(idOf(tableCode), table, columns, LoginContext.getAdminUserId());
        return true;
    }

    @Log
    @Operation(summary = "更新元表格元信息（仅名称/描述/状态，不动表结构）")
    @SaCheckPermission(value = "meta-table:edit", type = StpAdminUtil.TYPE)
    @PatchMapping("/{tableCode}")
    public Boolean updateMeta(@PathVariable String tableCode, @RequestBody @Valid MetaTableUpdateRequest request) {
        MetaTable table = request.toTable();
        table.setUpdaterId(LoginContext.getAdminUserId());
        metaTableAdminService.updateMeta(idOf(tableCode), table, LoginContext.getAdminUserId());
        return true;
    }

    @Operation(summary = "预览 Schema 变更（diff + 违规行数 + DDL，不执行）")
    @SaCheckPermission(value = "meta-table:edit", type = StpAdminUtil.TYPE)
    @PostMapping("/{tableCode}/schema-preview")
    public SchemaPreview schemaPreview(@PathVariable String tableCode,
            @RequestBody @Valid MetaTableUpdateRequest request) {
        return metaTableAdminService.previewSchema(idOf(tableCode), request.toTable(), request.toColumns());
    }

    @Operation(summary = "列出可导入的物理表")
    @SaCheckPermission(value = "meta-table:list", type = StpAdminUtil.TYPE)
    @GetMapping("/importable-tables")
    public List<ImportableTableInfo> importableTables() {
        return metaTableImportService.listImportable();
    }

    @Operation(summary = "预览物理表导入映射")
    @SaCheckPermission(value = "meta-table:list", type = StpAdminUtil.TYPE)
    @GetMapping("/import-preview")
    public TableImportPreview importPreview(@RequestParam String tableName) {
        return metaTableImportService.preview(tableName);
    }

    @Log
    @Operation(summary = "导入已有物理表")
    @SaCheckPermission(value = "meta-table:add", type = StpAdminUtil.TYPE)
    @PostMapping("/import")
    public Long importTable(@RequestBody @Valid MetaTableImportRequest request) {
        return metaTableImportService.importTable(
                request.getTableName(), request.getDisplayName(), request.getDescription(),
                LoginContext.getAdminUserId());
    }

    @Log
    @Operation(summary = "复制元表格")
    @SaCheckPermission(value = "meta-table:add", type = StpAdminUtil.TYPE)
    @PostMapping("/{tableCode}/copy")
    public String copy(@PathVariable String tableCode) {
        // tableCode is the public identity (ADR-0008); the database id differs per environment
        return metaTableAdminService.findById(metaTableAdminService.copy(idOf(tableCode))).getTableCode();
    }

    @Log
    @Operation(summary = "生成元表格代码")
    @SaCheckPermission(value = "meta-table:generate", type = StpAdminUtil.TYPE)
    @com.lesofn.archforge.infrastructure.annotation.RateLimit(key = "meta-table-generate", time = 60, maxCount = 5,
            limitType = com.lesofn.archforge.infrastructure.annotation.RateLimit.LimitType.USER)
    @PostMapping("/{tableCode}/generate")
    public MetaTableGenerateResponse generate(@PathVariable String tableCode,
            @RequestBody @Valid MetaTableGenerateRequest request) {
        MetaTable table = metaTableAdminService.findByCode(tableCode);
        List<MetaColumn> columns = metaTableAdminService.findColumns(idOf(table));

        Path projectRoot = codeGenWorkspaceResolver.resolve();

        Path backendDir = codeGenWorkspaceResolver.resolveBackendDir(request.getBackendDir(), tableCode);
        Path frontendDir = codeGenWorkspaceResolver.resolveFrontendDir(request.getFrontendDir(), tableCode);

        String basePath = request.getBasePath();
        if (basePath == null || basePath.isBlank()) {
            basePath = "/admin/" + com.lesofn.archforge.meta.table.api.codegen.CodeGenModelFactory.toModuleSlug(tableCode);
        }
        boolean overwrite = Boolean.TRUE.equals(request.getOverwrite());

        CodeGenOptions options = new CodeGenOptions();
        options.setProjectRoot(projectRoot);
        options.setBackendOutputDir(backendDir);
        options.setFrontendOutputDir(frontendDir);
        options.setBasePath(basePath);
        options.setOverwrite(overwrite);

        GeneratedResult result = metaTableCodeGenerator.generate(table, columns, options);

        MetaTableGenerateResponse response = new MetaTableGenerateResponse();
        response.setBackendDir(result.getBackendDir().toString());
        response.setFrontendDir(result.getFrontendDir().toString());
        response.setFiles(result.getFiles().size());
        response.setSkippedFiles(result.getActions().stream()
                .filter(action -> action
                        .action() == com.lesofn.archforge.meta.table.api.codegen.GeneratedResult.Action.SKIPPED_MODIFIED)
                .map(action -> projectRoot.relativize(action.path()).toString().replace('\\', '/'))
                .toList());
        return response;
    }

    @Operation(summary = "检查删除元表格")
    @SaCheckPermission(value = "meta-table:remove", type = StpAdminUtil.TYPE)
    @GetMapping("/{tableCode}/delete-check")
    public Long deleteCheck(@PathVariable String tableCode) {
        return metaTableAdminService.checkDelete(idOf(tableCode));
    }

    @Log
    @Operation(summary = "删除元表格")
    @SaCheckPermission(value = "meta-table:remove", type = StpAdminUtil.TYPE)
    @DeleteMapping("/{tableCode}")
    public Boolean delete(@PathVariable String tableCode, @RequestParam(defaultValue = "false") Boolean force) {
        metaTableAdminService.delete(idOf(tableCode), Boolean.TRUE.equals(force));
        return true;
    }

    @Operation(summary = "获取元表格 Schema 迁移历史")
    @SaCheckPermission(value = "meta-table:list", type = StpAdminUtil.TYPE)
    @GetMapping("/{tableCode}/migrations")
    public List<MetaTableMigration> migrations(@PathVariable String tableCode) {
        return metaTableMigrationService.listByTableId(idOf(tableCode));
    }

    @Log
    @Operation(summary = "导出元表格 Schema 迁移为 Flyway SQL")
    @SaCheckPermission(value = "meta-table:edit", type = StpAdminUtil.TYPE)
    @GetMapping("/{tableCode}/export-migration")
    public String exportMigration(@PathVariable String tableCode) throws IOException {
        Path projectRoot = codeGenWorkspaceResolver.resolve();
        Path outputDir = projectRoot.resolve(
                "archforge-builtin/archforge-meta-runtime/src/main/resources/db/migration/meta-table");
        Path file = metaTableMigrationExporter.export(idOf(tableCode), outputDir);
        return file.toString();
    }

    private Long idOf(String tableCode) {
        return idOf(metaTableAdminService.findByCode(tableCode));
    }

    private static Long idOf(MetaTable table) {
        return java.util.Objects.requireNonNull(table.getId());
    }
}
