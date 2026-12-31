package com.lesofn.archforge.server.admin.dto.request;

import com.lesofn.archforge.meta.table.api.domain.MetaTable;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSetter;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.jspecify.annotations.Nullable;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;
import lombok.Data;

/**
 * 元表格创建请求
 */
@Data
@SuppressWarnings("NullAway.Init")
public class MetaTableCreateRequest {

    @NotBlank
    private String tableCode;

    @NotBlank
    private String tableName;

    private String description;

    private String tablePrefix = "meta_";

    private Integer status = 1;

    @NotEmpty
    @Valid
    private List<MetaColumnRequest> columns;

    public List<com.lesofn.archforge.meta.table.api.domain.MetaColumn> toColumns() {
        return columns.stream().map(MetaColumnRequest::toColumn).toList();
    }

    /**
     * 转换为领域对象。
     */
    public MetaTable toTable() {
        MetaTable table = new MetaTable();
        table.setTableCode(tableCode);
        table.setTableName(tableName);
        table.setDescription(description);
        table.setTablePrefix(tablePrefix);
        table.setStatus(status);
        return table;
    }

    /**
     * 元表格字段请求
     */
    @Data
    public static class MetaColumnRequest {

        private Long id;

        @NotBlank
        private String columnCode;

        @NotBlank
        private String columnName;

        @NotBlank
        private String dataType;

        private Integer length;

        private Integer precision;

        private Integer scale;

        private Boolean nullable = true;

        private String defaultValue;

        private Boolean unique = false;

        private Boolean required = false;

        private Boolean searchable = true;

        private Boolean listVisible = true;

        private Boolean index = false;

        private String indexType;

        private String indexGroup;

        private Integer sort = 0;

        private String arrayElementType;

        private String searchType;

        private String dictCode;

        private List<com.lesofn.archforge.meta.table.api.domain.OptionItem> options;

        private String referenceTable;

        private String referenceColumn;

        private String displayExpression;

        private @Nullable Boolean departmentColumn = false;

        @JsonIgnore
        @Getter(AccessLevel.NONE)
        @Setter(AccessLevel.NONE)
        @ToString.Exclude
        private transient boolean departmentColumnRead;

        @JsonIgnore
        @Getter(AccessLevel.NONE)
        @Setter(AccessLevel.NONE)
        @ToString.Exclude
        private transient boolean tenantColumnRead;

        private Boolean ownerColumn = false;

        @JsonSetter("departmentColumn")
        public void readDepartmentColumn(@Nullable Boolean value) {
            if (tenantColumnRead && !Objects.equals(departmentColumn, value)) {
                throw new IllegalArgumentException("departmentColumn conflicts with tenantColumn");
            }
            departmentColumnRead = true;
            departmentColumn = value;
        }

        @JsonSetter("tenantColumn")
        @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
        public void readTenantColumn(@Nullable Boolean value) {
            if (departmentColumnRead && !Objects.equals(departmentColumn, value)) {
                throw new IllegalArgumentException("tenantColumn conflicts with departmentColumn");
            }
            tenantColumnRead = true;
            departmentColumn = value;
        }

        public com.lesofn.archforge.meta.table.api.domain.MetaColumn toColumn() {
            com.lesofn.archforge.meta.table.api.domain.MetaColumn column = new com.lesofn.archforge.meta.table.api.domain.MetaColumn();
            column.setId(id);
            column.setColumnCode(columnCode);
            column.setColumnName(columnName);
            column.setDataType(com.lesofn.archforge.meta.table.api.domain.MetaColumnType.of(dataType));
            column.setLength(length);
            column.setPrecision(precision);
            column.setScale(scale);
            column.setNullable(nullable);
            column.setDefaultValue(defaultValue);
            column.setUnique(unique);
            column.setRequired(required);
            column.setSearchable(searchable);
            column.setListVisible(listVisible);
            column.setIndex(index);
            column.setIndexType(indexType);
            column.setIndexGroup(indexGroup);
            column.setSort(sort);
            column.setOptions(options);
            column.setReferenceTable(referenceTable);
            column.setReferenceColumn(referenceColumn == null || referenceColumn.isEmpty() ? "id" : referenceColumn);
            column.setDisplayExpression(displayExpression);
            column.setDepartmentColumn(departmentColumn);
            column.setOwnerColumn(ownerColumn);
            column.setArrayElementType(arrayElementType);
            column.setSearchType(searchType);
            column.setDictCode(dictCode);
            return column;
        }
    }
}
