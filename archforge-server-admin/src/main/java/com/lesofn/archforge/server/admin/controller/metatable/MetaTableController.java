package com.lesofn.archforge.server.admin.controller.metatable;

import com.lesofn.archforge.infrastructure.annotation.Log;
import com.lesofn.archforge.infrastructure.auth.LoginContext;
import com.lesofn.archforge.infrastructure.config.ArchForgeProperties;
import com.lesofn.archforge.infrastructure.security.datascope.DataPermission;
import com.lesofn.archforge.meta.table.api.dto.ImportResponse;
import com.lesofn.archforge.meta.table.api.dto.MetaDataQuery;
import com.lesofn.archforge.meta.table.api.dto.MetaPageResponse;
import com.lesofn.archforge.meta.table.api.enums.MetaDataFormat;
import com.lesofn.archforge.meta.table.api.service.MetaTableCrudService;
import com.lesofn.archforge.server.admin.dto.AdminPageResponse;
import com.lesofn.archforge.server.admin.dto.request.MetaDataListRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import com.lesofn.archforge.meta.table.api.domain.MetaTable;
import com.lesofn.archforge.meta.table.api.service.MetaDefinitionRegistry;
import com.lesofn.archforge.meta.table.api.errors.MetaTableErrorCode;
import com.lesofn.archforge.meta.table.api.errors.MetaTableException;
import com.lesofn.archforge.server.admin.dto.MetaTableResponse;
import com.lesofn.archforge.server.admin.dto.request.MetaTableListRequest;
import com.lesofn.archforge.user.api.domain.SysUser;
import com.lesofn.archforge.user.api.service.SysUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import cn.dev33.satoken.annotation.SaCheckLogin;
import com.lesofn.archforge.server.admin.service.metatable.MetaTablePermission;
import com.lesofn.archforge.server.admin.service.metatable.MetaTablePermissionService;
import com.lesofn.archforge.infrastructure.auth.stp.StpAdminUtil;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 元表格运行期数据接口（动态 CRUD / 导入导出）。
 *
 * <p>
 * 常驻装配——运行期能力（meta-runtime）。表以 {@code tableCode} 寻址（P3-4-3 F3：稳定身份键，
 * 不暴露 DB 自增 id）。设计期端点（schema 管理 / 代码生成等）在
 * {@link MetaTableDesignerController}，由 {@code arch-forge.designer.enabled} 门控。
 */
@Tag(name = "元表格数据")
@SaCheckLogin(type = StpAdminUtil.TYPE)
@RestController
@RequiredArgsConstructor
@RequestMapping("/admin/meta-table")
public class MetaTableController {

    private final MetaTableCrudService metaTableCrudService;
    private final ArchForgeProperties archForgeProperties;
    private final MetaDefinitionRegistry definitions;
    private final SysUserService sysUserService;

    @Operation(summary = "获取已启用的元表格列表")
    @MetaTablePermission(value = MetaTablePermission.Action.LIST, catalog = true)
    @DataPermission
    @PostMapping
    public AdminPageResponse<MetaTableResponse> list(@RequestBody MetaTableListRequest request) {
        int currentPage = request.getCurrentPage() != null && request.getCurrentPage() > 0 ? request.getCurrentPage() : 1;
        int pageSize = request.getPageSize() != null && request.getPageSize() > 0 ? request.getPageSize() : 10;
        pageSize = Math.min(pageSize, Math.max(archForgeProperties.getMetaTable().getMaxPageSize(), 1));
        Page<MetaTable> page = MetaTablePermissionService.listReadable(definitions, request.getKeyword(),
                PageRequest.of(currentPage - 1, pageSize, Sort.by("tableCode")));
        Map<Long, String> userNames = buildUserNameMap(page.getContent());
        List<MetaTableResponse> tables = page.getContent().stream().map(table -> {
            MetaTableResponse response = MetaTableResponse.runtimeOf(table);
            response.setCreatorName(userNames.getOrDefault(table.getCreatorId(), ""));
            response.setUpdaterName(userNames.getOrDefault(table.getUpdaterId(), ""));
            return response;
        }).toList();
        return AdminPageResponse.of(tables, page.getTotalElements(), pageSize, currentPage);
    }

    @Operation(summary = "获取已启用元表格的只读定义")
    @MetaTablePermission(MetaTablePermission.Action.LIST)
    @DataPermission
    @GetMapping("/{tableCode}")
    public MetaTableResponse detail(@PathVariable String tableCode) {
        MetaDefinitionRegistry.TableSnapshot snapshot = definitions.find(tableCode)
                .filter(found -> found.table().isEnabled())
                .orElseThrow(() -> new MetaTableException(MetaTableErrorCode.META_TABLE_NOT_EXISTS));
        return MetaTableResponse.runtimeOf(snapshot.table(), snapshot.columns());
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

    @Operation(summary = "获取元表格数据")
    @MetaTablePermission(MetaTablePermission.Action.LIST)
    @DataPermission
    @PostMapping("/{tableCode}/data")
    public AdminPageResponse<Map<String, Object>> listData(
            @PathVariable String tableCode, @RequestBody MetaDataListRequest request) {
        int currentPage = request.getCurrentPage() != null && request.getCurrentPage() > 0
                ? request.getCurrentPage()
                : 1;
        int pageSize = request.getPageSize() != null && request.getPageSize() > 0
                ? request.getPageSize()
                : 10;
        pageSize = Math.min(pageSize, Math.max(archForgeProperties.getMetaTable().getMaxPageSize(), 1));
        boolean skipCount = Boolean.TRUE.equals(request.getSkipCount());
        MetaDataQuery query = new MetaDataQuery(request.getFilters(), currentPage, pageSize, request.getOrderBy(), request
                .getOrderDir(), skipCount);
        MetaPageResponse<Map<String, Object>> result = metaTableCrudService.list(tableCode, query);
        return AdminPageResponse.of(result.getList(), result.getTotal(), result.getPageSize(), result.getCurrentPage());
    }

    @Log(includeTarget = true)
    @Operation(summary = "新增元表格数据")
    @MetaTablePermission(MetaTablePermission.Action.ADD)
    @DataPermission
    @PostMapping("/{tableCode}/data/create")
    public Long createData(@PathVariable String tableCode, @RequestBody Map<String, Object> row) {
        return metaTableCrudService.insert(tableCode, row, LoginContext.getAdminUserId());
    }

    @Log(includeTarget = true)
    @Operation(summary = "修改元表格数据")
    @MetaTablePermission(MetaTablePermission.Action.EDIT)
    @DataPermission
    @PutMapping("/{tableCode}/data/{dataId}")
    public Boolean updateData(
            @PathVariable String tableCode,
            @PathVariable Long dataId,
            @RequestBody Map<String, Object> row) {
        return metaTableCrudService.update(tableCode, dataId, row, LoginContext.getAdminUserId());
    }

    @Log(includeTarget = true)
    @Operation(summary = "删除元表格数据")
    @MetaTablePermission(MetaTablePermission.Action.REMOVE)
    @DataPermission
    @PostMapping("/{tableCode}/data/{dataId}/delete")
    public Boolean deleteData(@PathVariable String tableCode, @PathVariable Long dataId) {
        return metaTableCrudService.softDelete(tableCode, dataId, LoginContext.getAdminUserId());
    }

    @Log(includeTarget = true)
    @Operation(summary = "导出元表格数据")
    @MetaTablePermission(MetaTablePermission.Action.EXPORT)
    @DataPermission
    @GetMapping("/{tableCode}/export")
    public void export(
            @PathVariable String tableCode,
            @RequestParam(defaultValue = "CSV") String format,
            @RequestParam(required = false) Optional<String> filters,
            HttpServletResponse response) throws IOException {
        MetaDataFormat dataFormat = MetaDataFormat.of(format);
        Map<String, Object> filterMap = parseExportFilters(filters.orElse(null));
        String suffix = switch (dataFormat) {
            case CSV -> ".csv";
            case JSON -> ".json";
            default -> ".xlsx";
        };
        String contentType = switch (dataFormat) {
            case CSV -> "text/csv";
            case JSON -> "application/json";
            default -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
        };
        // Export fully into a temp file before touching response headers/body: a mid-export failure must
        // surface as the standard error envelope, never as HTTP 200 with a truncated/corrupt download.
        Path tempFile = Files.createTempFile("meta-export-", suffix,
                java.nio.file.attribute.PosixFilePermissions.asFileAttribute(
                        java.nio.file.attribute.PosixFilePermissions.fromString("rw-------")));
        try {
            try (OutputStream out = Files.newOutputStream(tempFile)) {
                metaTableCrudService.export(tableCode, dataFormat, filterMap, out);
            }
            // tableCode is a raw path segment: only identifier chars may reach the header (no quote/CRLF splitting).
            String fileName = "meta_table_" + tableCode.replaceAll("[^A-Za-z0-9_]", "_") + suffix;
            response.setContentType(contentType);
            response.setHeader(HttpHeaders.CONTENT_DISPOSITION,
                    ContentDisposition.attachment().filename(fileName).build().toString());
            Files.copy(tempFile, response.getOutputStream());
            response.getOutputStream().flush();
        } finally {
            Files.deleteIfExists(tempFile);
        }
    }

    private static @Nullable Map<String, Object> parseExportFilters(@Nullable String filters) {
        if (filters == null || filters.isBlank()) {
            return null;
        }
        try {
            tools.jackson.databind.JsonNode node = FILTERS_JSON.readTree(filters);
            if (!node.isObject()) {
                throw new MetaTableException(MetaTableErrorCode.META_QUERY_PARAM_INVALID, "filters 必须是 JSON 对象");
            }
            return FILTERS_JSON.convertValue(node, new tools.jackson.core.type.TypeReference<Map<String, Object>>() {
            });
        } catch (MetaTableException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new MetaTableException(MetaTableErrorCode.META_QUERY_PARAM_INVALID, "filters JSON 解析失败: " + e.getMessage());
        }
    }

    private static final tools.jackson.databind.json.JsonMapper FILTERS_JSON = tools.jackson.databind.json.JsonMapper.builder()
            .build();

    @Log(includeTarget = true)
    @Operation(summary = "导入元表格数据")
    @MetaTablePermission(MetaTablePermission.Action.IMPORT)
    @DataPermission
    @PostMapping("/{tableCode}/import")
    public ImportResponse importData(
            @PathVariable String tableCode,
            @RequestParam(defaultValue = "CSV") String format,
            @RequestPart("file") MultipartFile file) throws IOException {
        MetaDataFormat dataFormat = MetaDataFormat.of(format);
        return metaTableCrudService.importData(tableCode, dataFormat, file.getInputStream(), LoginContext
                .getAdminUserId());
    }
}
