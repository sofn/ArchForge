package com.lesofn.archforge.meta.table.api.codegen;

import com.google.common.base.Splitter;
import com.lesofn.archforge.meta.table.api.codegen.extension.CodeGenExtensionRegistry;
import com.lesofn.archforge.meta.table.api.ddl.ColumnTypeResolver;
import com.lesofn.archforge.meta.table.api.domain.MetaColumn;
import com.lesofn.archforge.meta.table.api.domain.MetaColumnType;
import com.lesofn.archforge.meta.table.api.domain.MetaTable;
import com.lesofn.archforge.meta.table.api.domain.OptionItem;
import com.lesofn.archforge.meta.table.api.errors.MetaTableException;
import com.lesofn.archforge.meta.table.api.service.DictionaryProvider;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

public final class CodeGenModelFactory {

    private static final Pattern NON_ALPHANUMERIC = Pattern.compile("[^A-Za-z0-9]+");
    private static final Pattern SAFE_BASE_PATH = Pattern.compile("^/[A-Za-z0-9/_-]+$");
    /** Kernel and shell packages a generated module must never land in. */
    private static final Set<String> RESERVED_PACKAGES = Set.of(
            "common", "infrastructure", "server", "starter", "cli", "meta", "user");

    private CodeGenModelFactory() {
    }

    public static Map<String, Object> buildModel(MetaTable table, List<MetaColumn> columns, CodeGenOptions options,
            CodeGenExtensionRegistry extensionRegistry, DictionaryProvider dictionaryProvider) {
        if (extensionRegistry == null) {
            extensionRegistry = new CodeGenExtensionRegistry();
        }

        Map<String, Object> model = new LinkedHashMap<>();
        String tableCode = table.getTableCode();
        String tableName = table.getTableName();
        String javaPackage = toJavaPackage(tableCode);
        String className = toClassName(tableCode);
        String basePath = options.getBasePath();
        if (basePath == null || basePath.isBlank()) {
            basePath = "/admin/" + toModuleSlug(tableCode);
        } else {
            validateBasePath(basePath);
        }
        @Nullable
        String configuredBasePackage = options.getBasePackage();
        String packageBase = configuredBasePackage != null && !configuredBasePackage.isBlank()
                ? validateBasePackage(configuredBasePackage)
                : "com.lesofn.archforge." + validateModulePackage(javaPackage);
        String safeTableName = tableName == null ? "" : tableName;

        model.put("tableCode", tableCode);
        model.put("tableName", safeTableName);
        model.put("tableNameJava", escapeJavaString(safeTableName));
        model.put("tableNameSql", escapeSqlString(safeTableName));
        model.put("tableNameSqlComment", escapeSqlComment(safeTableName));
        model.put("tableNameSqlJson", escapeSqlString(escapeJavaString(safeTableName)));
        model.put("tableNameJs", escapeJsString(safeTableName));
        model.put("tableNameHtml", escapeHtml(safeTableName));
        model.put("description", table.getDescription() == null ? "" : table.getDescription());
        model.put("tableId", table.getId());
        model.put("javaPackage", javaPackage);
        model.put("className", className);
        model.put("entityName", className);
        model.put("packageBase", packageBase);
        model.put("basePath", basePath);
        model.put("moduleCode", resolveErrorModuleCode(options.getErrorModuleCode(), tableCode));
        model.put("moduleSlug", toModuleSlug(tableCode));
        model.put("moduleId", toModuleSlug(tableCode));
        model.put("physicalTableName", table.physicalTableName());
        Comparator<MetaColumn> scopeOrder = Comparator.comparing(MetaColumn::getSort,
                Comparator.nullsLast(Comparator.naturalOrder()));
        String ownerField = columns.stream().filter(MetaColumn::isOwnerColumn).min(scopeOrder)
                .map(column -> toCamelCase(column.getColumnCode())).orElse("creatorId");
        String departmentField = columns.stream().filter(MetaColumn::isDepartmentColumn).min(scopeOrder)
                .map(column -> toCamelCase(column.getColumnCode())).orElse(ownerField);
        model.put("ownerField", ownerField);
        model.put("departmentField", departmentField);
        model.put("hasDepartmentColumn", columns.stream().anyMatch(MetaColumn::isDepartmentColumn));

        List<MetaColumn> workingColumns = new ArrayList<>(columns);
        extensionRegistry.beforeBuildModel(table, workingColumns, options, model);

        CodeGenTypeRegistry typeRegistry = new CodeGenTypeRegistry();
        List<CodeGenColumn> codeGenColumns = new ArrayList<>();
        for (MetaColumn column : workingColumns) {
            CodeGenColumn col = toCodeGenColumn(column, typeRegistry, dictionaryProvider);
            codeGenColumns.add(col);
        }

        List<Map<String, Object>> columnModels = new ArrayList<>();
        for (CodeGenColumn col : codeGenColumns) {
            columnModels.add(toMap(col));
        }
        model.put("columns", columnModels);

        extensionRegistry.afterBuildModel(table, workingColumns, options, model);

        List<Map<String, Object>> searchableColumns = new ArrayList<>();
        List<Map<String, Object>> listVisibleColumns = new ArrayList<>();
        List<Map<String, Object>> requiredColumns = new ArrayList<>();
        List<Map<String, Object>> keywordColumns = new ArrayList<>();
        for (Map<String, Object> col : columnModels) {
            if (Boolean.TRUE.equals(col.get("searchable"))) {
                searchableColumns.add(col);
            }
            if (Boolean.TRUE.equals(col.get("listVisible"))) {
                listVisibleColumns.add(col);
            }
            if (Boolean.TRUE.equals(col.get("required"))) {
                requiredColumns.add(col);
            }
            if (Boolean.TRUE.equals(col.get("keywordSearchable"))) {
                keywordColumns.add(col);
            }
        }
        model.put("searchableColumns", searchableColumns);
        model.put("listVisibleColumns", listVisibleColumns);
        model.put("requiredColumns", requiredColumns);
        model.put("keywordColumns", keywordColumns);
        boolean hasOptionalColumns = codeGenColumns.stream().anyMatch(col -> !col.isRequired());
        model.put("hasOptionalColumns", hasOptionalColumns);

        Set<String> imports = new LinkedHashSet<>();
        Set<String> jpaImports = new LinkedHashSet<>();
        Set<String> validatorImports = new LinkedHashSet<>();
        for (CodeGenColumn col : codeGenColumns) {
            imports.addAll(col.getImports());
            jpaImports.addAll(col.getJpaImports());
            validatorImports.addAll(col.getValidatorImports());
        }

        Set<String> entityImports = new TreeSet<>(imports);
        entityImports.addAll(jpaImports);
        entityImports.addAll(List.of(
                "com.lesofn.archforge.common.repository.BaseEntity",
                packageBase + ".api.dto." + className + "CreateRequest",
                packageBase + ".api.dto." + className + "UpdateRequest",
                "jakarta.persistence.Entity", "jakarta.persistence.GeneratedValue",
                "jakarta.persistence.GenerationType", "jakarta.persistence.Id", "jakarta.persistence.Table",
                "lombok.EqualsAndHashCode", "lombok.Getter", "lombok.NoArgsConstructor", "lombok.Setter",
                "lombok.ToString"));
        boolean usesColumn = codeGenColumns.stream()
                .anyMatch(col -> col.getJpaAnnotations().stream().anyMatch(anno -> anno.startsWith("@Column")));
        if (usesColumn) {
            entityImports.add("jakarta.persistence.Column");
        }
        if (hasOptionalColumns) {
            entityImports.add("org.jspecify.annotations.Nullable");
        }
        Set<String> searchableImports = new TreeSet<>();
        Set<String> listVisibleImports = new TreeSet<>();
        for (CodeGenColumn col : codeGenColumns) {
            if (col.isSearchable()) {
                searchableImports.addAll(col.getImports());
            }
            if (col.isListVisible()) {
                listVisibleImports.addAll(col.getImports());
            }
        }

        model.put("imports", new ArrayList<>(imports));
        model.put("searchableImports", new ArrayList<>(searchableImports));
        model.put("listVisibleImports", new ArrayList<>(listVisibleImports));
        model.put("entityImports", new ArrayList<>(entityImports));
        model.put("validatorImports", new ArrayList<>(validatorImports));

        return model;
    }

    private static CodeGenColumn toCodeGenColumn(MetaColumn column, CodeGenTypeRegistry typeRegistry,
            DictionaryProvider dictionaryProvider) {
        CodeGenColumn col = new CodeGenColumn();
        col.setColumnCode(column.getColumnCode());
        col.setFieldName(toCamelCase(column.getColumnCode()));
        col.setColumnName(column.getColumnName() == null ? column.getColumnCode() : column.getColumnName());
        col.setDataType(column.getDataType());
        col.setSearchable(Boolean.TRUE.equals(column.getSearchable()));
        col.setListVisible(Boolean.TRUE.equals(column.getListVisible()));
        col.setRequired(Boolean.TRUE.equals(column.getRequired()));
        col.setUnique(Boolean.TRUE.equals(column.getUnique()));
        col.setIndexed(column.isIndexedColumn());
        col.setNullable(column.isNullableColumn());
        col.setLength(column.getLength());
        col.setPrecision(column.getPrecision());
        col.setScale(column.getScale());
        col.setDictCode(column.getDictCode());
        col.setHasDict(column.getDataType() == MetaColumnType.ENUM && column.getDictCode() != null && !column.getDictCode()
                .isEmpty());
        col.setOptions(buildOptions(column.getOptions()));
        col.setHasOptions(column.getDataType() == MetaColumnType.ENUM && !col.isHasDict() && column.getOptions() != null &&
                !column
                        .getOptions().isEmpty());
        col.setArrayElementType(column.getArrayElementType());
        col.setReferenceTable(column.getReferenceTable());
        col.setReferenceColumn(column.getReferenceColumn());
        col.setDisplayExpression(column.getDisplayExpression());

        ColumnTypeResolver typeResolver = new ColumnTypeResolver();
        col.setSqlType(typeResolver.resolve(column));
        String defaultValue = column.getDefaultValue();
        boolean hasDefault = defaultValue != null && !defaultValue.isEmpty();
        col.setHasSqlDefault(hasDefault);
        col.setSqlDefault(hasDefault ? typeResolver.formatDefaultValue(column) : "");

        typeRegistry.resolve(column.getDataType()).enrich(col, column);

        if (col.isHasDict() && dictionaryProvider != null) {
            List<OptionItem> dictItems = dictionaryProvider.findItems(column.getDictCode());
            col.setOptions(buildOptions(dictItems));
            col.setHasOptions(!dictItems.isEmpty());
        }

        return col;
    }

    private static Map<String, Object> toMap(CodeGenColumn col) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("columnCode", col.getColumnCode());
        map.put("fieldName", col.getFieldName());
        map.put("columnName", col.getColumnName());
        map.put("columnNameJs", escapeJsString(col.getColumnName()));
        map.put("columnNameHtml", escapeHtml(col.getColumnName()));
        map.put("columnNameVueJs", escapeHtml(escapeJsString(col.getColumnName())));
        map.put("dataType", col.getDataType().name());
        map.put("javaType", col.getJavaType());
        map.put("tsType", col.getTsType());
        map.put("sqlType", col.getSqlType());
        map.put("sqlDefault", col.getSqlDefault());
        map.put("hasSqlDefault", col.isHasSqlDefault());
        map.put("componentType", col.getComponentType());
        map.put("inputType", col.getInputType());
        map.put("dateType", col.getDateType());
        map.put("dateValueFormat", col.getDateValueFormat());
        map.put("javaDefaultValue", col.getJavaDefaultValue());
        map.put("tsDefaultValue", col.getTsDefaultValue());
        map.put("searchCondition", col.getSearchCondition());
        map.put("searchPredicate", col.getSearchPredicate());
        map.put("keywordPredicate", col.getKeywordPredicate());
        map.put("jpaAnnotations", col.getJpaAnnotations());
        map.put("validatorAnnotations", col.getValidatorAnnotations());
        map.put("options", col.getOptions());
        map.put("hasOptions", col.isHasOptions());
        map.put("dictCode", col.getDictCode());
        map.put("hasDict", col.isHasDict());
        map.put("searchable", col.isSearchable());
        map.put("listVisible", col.isListVisible());
        map.put("required", col.isRequired());
        map.put("unique", col.isUnique());
        map.put("indexed", col.isIndexed());
        map.put("nullable", col.isNullable());
        map.put("length", col.getLength());
        map.put("precision", col.getPrecision());
        map.put("scale", col.getScale());
        map.put("arrayElementType", col.getArrayElementType());
        map.put("searchType", col.getSearchType());
        map.put("rangeSearch", col.isRangeSearch());
        map.put("fileSizeLimit", col.getFileSizeLimit());
        map.put("isString", col.isString());
        map.put("isText", col.isText());
        map.put("isJson", col.isJson());
        map.put("isFile", col.isFile());
        map.put("isImage", col.isImage());
        map.put("isMultiImage", col.isMultiImage());
        map.put("isEnum", col.isEnum());
        map.put("isInteger", col.isInteger());
        map.put("isDecimal", col.isDecimal());
        map.put("isBoolean", col.isBoolean());
        map.put("isDate", col.isDate());
        map.put("isDateTime", col.isDateTime());
        map.put("isUuid", col.isUuid());
        map.put("isTimestampTz", col.isTimestampTz());
        map.put("isArray", col.isArray());
        map.put("isGeo", col.isGeo());
        map.put("isReference", col.isReference());
        map.put("referenceTable", col.getReferenceTable());
        map.put("referenceColumn", col.getReferenceColumn());
        map.put("displayExpression", col.getDisplayExpression());
        map.put("likeSearch", col.isLikeSearch());
        map.put("keywordSearchable", col.isKeywordSearchable());
        return map;
    }

    private static List<Map<String, Object>> buildOptions(List<OptionItem> options) {
        List<Map<String, Object>> result = new ArrayList<>();
        if (options == null) {
            return result;
        }
        for (OptionItem option : options) {
            Map<String, Object> map = new LinkedHashMap<>();
            String label = option.getLabel() == null ? "" : option.getLabel();
            String value = option.getValue() == null ? "" : String.valueOf(option.getValue());
            map.put("label", label);
            map.put("value", value);
            map.put("labelJs", escapeJsString(label));
            map.put("valueJs", escapeJsString(value));
            map.put("labelHtml", escapeHtml(label));
            map.put("valueHtml", escapeHtml(value));
            result.add(map);
        }
        return result;
    }

    public static void validateBasePath(String basePath) {
        if (basePath == null || !SAFE_BASE_PATH.matcher(basePath).matches() || basePath.contains("..")) {
            throw new MetaTableException("Invalid basePath for code generation: " + basePath);
        }
    }

    public static String escapeJavaString(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '\\' -> sb.append("\\\\");
                case '"' -> sb.append("\\\"");
                case '\r' -> sb.append("\\r");
                case '\n' -> sb.append("\\n");
                case '\t' -> sb.append("\\t");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }

    public static String escapeJsString(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '\\' -> sb.append("\\\\");
                case '"' -> sb.append("\\\"");
                case '\'' -> sb.append("\\'");
                case '`' -> sb.append("\\`");
                case '$' -> sb.append("\\$");
                case '\r' -> sb.append("\\r");
                case '\n' -> sb.append("\\n");
                case '\t' -> sb.append("\\t");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }

    public static String escapeSqlString(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        return value.replace("\r", " ").replace("\n", " ").replace("'", "''");
    }

    public static String escapeSqlComment(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        return value.replace("\r", " ").replace("\n", " ");
    }

    public static String escapeHtml(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '&' -> sb.append("&amp;");
                case '"' -> sb.append("&quot;");
                case '\'' -> sb.append("&#39;");
                case '<' -> sb.append("&lt;");
                case '>' -> sb.append("&gt;");
                case '\r', '\n' -> sb.append(' ');
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }

    public static String toJavaPackage(String tableCode) {
        return tableCode.replaceAll("[^A-Za-z0-9]", "").toLowerCase(Locale.ROOT);
    }

    public static String toClassName(String tableCode) {
        Iterable<String> parts = Splitter.on(NON_ALPHANUMERIC).split(tableCode);
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) {
                continue;
            }
            sb.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) {
                sb.append(part.substring(1).toLowerCase(Locale.ROOT));
            }
        }
        return sb.toString();
    }

    public static String toCamelCase(String columnCode) {
        List<String> parts = Splitter.on(NON_ALPHANUMERIC).splitToList(columnCode);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            String part = parts.get(i);
            if (part.isEmpty()) {
                continue;
            }
            if (i == 0) {
                sb.append(part.substring(0, 1).toLowerCase(Locale.ROOT));
                if (part.length() > 1) {
                    sb.append(part.substring(1).toLowerCase(Locale.ROOT));
                }
            } else {
                sb.append(Character.toUpperCase(part.charAt(0)));
                if (part.length() > 1) {
                    sb.append(part.substring(1).toLowerCase(Locale.ROOT));
                }
            }
        }
        return sb.toString();
    }

    static int resolveErrorModuleCode(@Nullable Integer requested, String tableCode) {
        if (requested == null) {
            return 50 + Math.floorMod(tableCode.hashCode(), 50);
        }
        if (requested < 1 || requested > 99) {
            throw new MetaTableException("errorModuleCode must be 1..99 (code = project*10000 + module*100 + node): " +
                    requested);
        }
        return requested;
    }

    private static String validateModulePackage(String javaPackage) {
        if (javaPackage.isEmpty() || RESERVED_PACKAGES.contains(javaPackage)) {
            throw new MetaTableException("tableCode maps to a reserved package: " + javaPackage);
        }
        return javaPackage;
    }

    private static String validateBasePackage(String basePackage) {
        if (!basePackage.startsWith("com.lesofn.archforge.")) {
            throw new MetaTableException("basePackage must start with com.lesofn.archforge.: " + basePackage);
        }
        String firstSegment = basePackage.substring("com.lesofn.archforge.".length()).split("\\.", 2)[0];
        if (RESERVED_PACKAGES.contains(firstSegment)) {
            throw new MetaTableException("basePackage maps to a reserved package: " + basePackage);
        }
        String[] segments = basePackage.split("\\.", -1);
        boolean valid = segments.length >= 2;
        for (int i = 0; valid && i < segments.length; i++) {
            valid = isJavaIdentifierSegment(segments[i]);
        }
        if (!valid) {
            throw new MetaTableException("Invalid basePackage for code generation: " + basePackage);
        }
        return basePackage;
    }

    private static boolean isJavaIdentifierSegment(String segment) {
        if (segment.isEmpty() || segment.charAt(0) < 'a' || segment.charAt(0) > 'z') {
            return false;
        }
        for (int i = 1; i < segment.length(); i++) {
            char c = segment.charAt(i);
            if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9'))) {
                return false;
            }
        }
        return true;
    }

    /** 模块目录/Flyway 迁移目录使用的 kebab-case slug（如 {@code smoke_order} → {@code smoke-order}）。 */
    public static String toModuleSlug(String tableCode) {
        return NON_ALPHANUMERIC.matcher(tableCode.toLowerCase(Locale.ROOT)).replaceAll("-");
    }
}
