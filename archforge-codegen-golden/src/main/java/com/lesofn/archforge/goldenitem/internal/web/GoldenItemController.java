package com.lesofn.archforge.goldenitem.internal.web;

import com.lesofn.archforge.goldenitem.api.dto.GoldenItemCreateRequest;
import com.lesofn.archforge.goldenitem.api.dto.GoldenItemListRequest;
import com.lesofn.archforge.goldenitem.api.dto.GoldenItemPageResult;
import com.lesofn.archforge.goldenitem.api.dto.GoldenItemResponse;
import com.lesofn.archforge.goldenitem.api.dto.GoldenItemUpdateRequest;
import com.lesofn.archforge.goldenitem.internal.service.GoldenItemService;
import cn.dev33.satoken.annotation.SaCheckPermission;
import com.lesofn.archforge.infrastructure.auth.stp.StpAdminUtil;
import com.lesofn.archforge.infrastructure.frame.context.RequestContext;
import com.lesofn.archforge.infrastructure.security.datascope.DataPermission;
import com.lesofn.archforge.meta.table.api.dto.ImportResponse;
import com.lesofn.archforge.meta.table.api.enums.MetaDataFormat;
import com.lesofn.archforge.meta.table.api.service.MetaTableCrudService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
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

@Tag(name = "Golden item")
@RestController
@RequiredArgsConstructor
@RequestMapping("/admin/golden-item")
public class GoldenItemController {

    private static final String TABLE_CODE = "golden_item";

    private final GoldenItemService goldenItemService;
    private final MetaTableCrudService metaTableCrudService;

    @Operation(summary = "获取Golden item列表")
    @SaCheckPermission(value = "golden_item:list", type = StpAdminUtil.TYPE)
    @PostMapping
    public GoldenItemPageResult<GoldenItemResponse> list(@RequestBody @Valid GoldenItemListRequest request) {
        return goldenItemService.list(request);
    }

    @Operation(summary = "创建Golden item")
    @SaCheckPermission(value = "golden_item:add", type = StpAdminUtil.TYPE)
    @PostMapping("/create")
    public Long create(@RequestBody @Valid GoldenItemCreateRequest request) {
        return goldenItemService.create(request);
    }

    @Operation(summary = "更新Golden item")
    @SaCheckPermission(value = "golden_item:edit", type = StpAdminUtil.TYPE)
    @PutMapping("/{id}")
    public Boolean update(@PathVariable Long id, @RequestBody @Valid GoldenItemUpdateRequest request) {
        request.setId(id);
        return goldenItemService.update(request);
    }

    @Operation(summary = "删除Golden item")
    @SaCheckPermission(value = "golden_item:remove", type = StpAdminUtil.TYPE)
    @DeleteMapping("/{id}")
    public Boolean delete(@PathVariable Long id) {
        return goldenItemService.delete(id);
    }

    @Operation(summary = "获取Golden item详情")
    @SaCheckPermission(value = "golden_item:list", type = StpAdminUtil.TYPE)
    @GetMapping("/{id}")
    public GoldenItemResponse detail(@PathVariable Long id) {
        return goldenItemService.detail(id);
    }

    @Operation(summary = "导出Golden item数据")
    @SaCheckPermission(value = "golden_item:export", type = StpAdminUtil.TYPE)
    @DataPermission
    @GetMapping("/export")
    public void export(@RequestParam(defaultValue = "EXCEL") String format, HttpServletResponse response) throws IOException {
        MetaDataFormat dataFormat = MetaDataFormat.of(format);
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
        response.setContentType(contentType);
        response.setHeader("Content-Disposition", "attachment; filename=" + TABLE_CODE + suffix);
        metaTableCrudService.export(TABLE_CODE, dataFormat, response.getOutputStream());
    }

    @Operation(summary = "导入Golden item数据")
    @SaCheckPermission(value = "golden_item:import", type = StpAdminUtil.TYPE)
    @DataPermission
    @PostMapping("/import")
    public ImportResponse importData(RequestContext rc, @RequestParam(defaultValue = "CSV") String format,
            @RequestPart("file") MultipartFile file) throws IOException {
        return metaTableCrudService.importData(TABLE_CODE, MetaDataFormat.of(format), file.getInputStream(), rc
                .getCurrentUid());
    }
}
