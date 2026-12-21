package ${packageBase}.internal.web;

import ${packageBase}.api.dto.${entityName}CreateRequest;
import ${packageBase}.api.dto.${entityName}ListRequest;
import ${packageBase}.api.dto.${entityName}PageResult;
import ${packageBase}.api.dto.${entityName}Response;
import ${packageBase}.api.dto.${entityName}UpdateRequest;
import ${packageBase}.internal.service.${entityName}Service;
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

@Tag(name = "${tableNameJava}")
@RestController
@RequiredArgsConstructor
@RequestMapping("${basePath}")
public class ${entityName}Controller {

    private static final String TABLE_CODE = "${tableCode}";

    private final ${entityName}Service ${entityName?uncap_first}Service;
    private final MetaTableCrudService metaTableCrudService;

    @Operation(summary = "获取${tableNameJava}列表")
    @SaCheckPermission(value = "${tableCode}:list", type = StpAdminUtil.TYPE)
    @PostMapping
    public ${entityName}PageResult<${entityName}Response> list(@RequestBody @Valid ${entityName}ListRequest request) {
        return ${entityName?uncap_first}Service.list(request);
    }

    @Operation(summary = "创建${tableNameJava}")
    @SaCheckPermission(value = "${tableCode}:add", type = StpAdminUtil.TYPE)
    @PostMapping("/create")
    public Long create(@RequestBody @Valid ${entityName}CreateRequest request) {
        return ${entityName?uncap_first}Service.create(request);
    }

    @Operation(summary = "更新${tableNameJava}")
    @SaCheckPermission(value = "${tableCode}:edit", type = StpAdminUtil.TYPE)
    @PutMapping("/{id}")
    public Boolean update(@PathVariable Long id, @RequestBody @Valid ${entityName}UpdateRequest request) {
        request.setId(id);
        return ${entityName?uncap_first}Service.update(request);
    }

    @Operation(summary = "删除${tableNameJava}")
    @SaCheckPermission(value = "${tableCode}:remove", type = StpAdminUtil.TYPE)
    @DeleteMapping("/{id}")
    public Boolean delete(@PathVariable Long id) {
        return ${entityName?uncap_first}Service.delete(id);
    }

    @Operation(summary = "获取${tableNameJava}详情")
    @SaCheckPermission(value = "${tableCode}:list", type = StpAdminUtil.TYPE)
    @GetMapping("/{id}")
    public ${entityName}Response detail(@PathVariable Long id) {
        return ${entityName?uncap_first}Service.detail(id);
    }

    @Operation(summary = "导出${tableNameJava}数据")
    @SaCheckPermission(value = "${tableCode}:export", type = StpAdminUtil.TYPE)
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

    @Operation(summary = "导入${tableNameJava}数据")
    @SaCheckPermission(value = "${tableCode}:import", type = StpAdminUtil.TYPE)
    @DataPermission
    @PostMapping("/import")
    public ImportResponse importData(RequestContext rc, @RequestParam(defaultValue = "CSV") String format, @RequestPart("file") MultipartFile file) throws IOException {
        return metaTableCrudService.importData(TABLE_CODE, MetaDataFormat.of(format), file.getInputStream(), rc.getCurrentUid());
    }
}
