package com.lesofn.archforge.meta.table.api.codegen.handler;

import com.lesofn.archforge.meta.table.api.codegen.CodeGenColumn;
import com.lesofn.archforge.meta.table.api.codegen.CodeGenTypeHandler;
import com.lesofn.archforge.meta.table.api.domain.MetaColumn;
import com.lesofn.archforge.meta.table.api.domain.MetaColumnType;
import com.lesofn.archforge.meta.table.api.domain.OptionItem;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

public class DefaultCodeGenTypeHandler implements CodeGenTypeHandler {

    @Override
    public boolean supports(MetaColumnType type) {
        return true;
    }

    @Override
    public void enrich(CodeGenColumn col, MetaColumn meta) {
        MetaColumnType type = meta.getDataType();
        setTypeFlags(col, type);
        switch (type) {
            case STRING -> handleString(col);
            case TEXT -> handleText(col);
            case INTEGER -> handleInteger(col);
            case DECIMAL -> handleDecimal(col);
            case BOOLEAN -> handleBoolean(col);
            case DATE -> handleDate(col);
            case DATETIME -> handleDateTime(col);
            case ENUM -> handleEnum(col, meta);
            case JSON -> handleJson(col);
            case FILE -> handleFile(col, meta);
            case IMAGE -> handleImage(col, meta);
            case MULTI_IMAGE -> handleMultiImage(col, meta);
            case UUID -> handleUuid(col);
            case TIMESTAMPTZ -> handleTimestampTz(col);
            case ARRAY -> handleArray(col, meta);
            case GEO -> handleGeo(col);
            case REFERENCE -> handleReference(col);
        }
        setSearchAttributes(col, meta);
        col.setSearchCondition(buildSearchCondition(col));
        col.setSearchPredicate(buildSearchPredicate(col));
        col.setKeywordPredicate(buildKeywordPredicate(col));
    }

    private void setSearchAttributes(CodeGenColumn col, MetaColumn meta) {
        String searchType = resolveSearchType(meta, defaultSearchType(meta.getDataType()));
        col.setSearchType(searchType);
        col.setLikeSearch("LIKE".equalsIgnoreCase(searchType));
        col.setRangeSearch("RANGE".equalsIgnoreCase(searchType));
    }

    private void setTypeFlags(CodeGenColumn col, MetaColumnType type) {
        col.setString(type == MetaColumnType.STRING);
        col.setText(type == MetaColumnType.TEXT);
        col.setJson(type == MetaColumnType.JSON);
        col.setFile(type == MetaColumnType.FILE);
        col.setImage(type == MetaColumnType.IMAGE);
        col.setMultiImage(type == MetaColumnType.MULTI_IMAGE);
        col.setEnumType(type == MetaColumnType.ENUM);
        col.setInteger(type == MetaColumnType.INTEGER);
        col.setDecimal(type == MetaColumnType.DECIMAL);
        col.setBooleanType(type == MetaColumnType.BOOLEAN);
        col.setDate(type == MetaColumnType.DATE);
        col.setDateTime(type == MetaColumnType.DATETIME);
        col.setUuid(type == MetaColumnType.UUID);
        col.setTimestampTz(type == MetaColumnType.TIMESTAMPTZ);
        col.setArray(type == MetaColumnType.ARRAY);
        col.setGeo(type == MetaColumnType.GEO);
        col.setReference(type == MetaColumnType.REFERENCE);
    }

    private void handleString(CodeGenColumn col) {
        col.setJavaType("String");
        col.setTsType("string");
        col.setComponentType("input");
        col.setInputType("text");
        col.setLikeSearch(true);
        col.setKeywordSearchable(true);
        int len = defaultLength(col.getLength(), 255);
        col.setLength(len);
        col.setJavaDefaultValue(escape("测试"));
        col.setTsDefaultValue(escape(""));
        addStringValidators(col, len);
        addColumnAnnotation(col);
    }

    private void handleText(CodeGenColumn col) {
        col.setJavaType("String");
        col.setTsType("string");
        col.setComponentType("input");
        col.setInputType("textarea");
        col.setLikeSearch(true);
        col.setKeywordSearchable(true);
        int len = defaultLength(col.getLength(), 2000);
        col.setLength(len);
        col.setJavaDefaultValue(escape("测试文本"));
        col.setTsDefaultValue(escape(""));
        addStringValidators(col, len);
        addColumnAnnotation(col);
    }

    private void handleInteger(CodeGenColumn col) {
        col.setJavaType("Long");
        col.setTsType("number");
        col.setComponentType("input-number");
        col.setInputType("number");
        col.setJavaDefaultValue("1L");
        col.setTsDefaultValue("0");
        addNotNullValidator(col);
        addColumnAnnotation(col);
    }

    private void handleDecimal(CodeGenColumn col) {
        col.setJavaType("BigDecimal");
        col.setTsType("number");
        col.setComponentType("input-number");
        col.setInputType("number");
        int precision = defaultInt(col.getPrecision(), 10);
        int scale = defaultInt(col.getScale(), 2);
        col.setPrecision(precision);
        col.setScale(scale);
        col.setJavaDefaultValue("new BigDecimal(\"1.00\")");
        col.setTsDefaultValue("0");
        col.getImports().add("java.math.BigDecimal");
        if (col.isRequired()) {
            col.getValidatorAnnotations().add("@NotNull(message = \"" +
                    com.lesofn.archforge.meta.table.api.codegen.CodeGenModelFactory.escapeJavaString(col.getColumnName()) +
                    "不能为空\")");
            int integerPart = Math.max(0, precision - scale);
            col.getValidatorAnnotations().add("@Digits(integer = " + integerPart + ", fraction = " + scale + ", message = \"" +
                    com.lesofn.archforge.meta.table.api.codegen.CodeGenModelFactory.escapeJavaString(col.getColumnName()) +
                    "格式不正确\")");
            col.getValidatorImports().add("jakarta.validation.constraints.NotNull");
            col.getValidatorImports().add("jakarta.validation.constraints.Digits");
        }
        addColumnAnnotation(col);
    }

    private void handleBoolean(CodeGenColumn col) {
        col.setJavaType("Boolean");
        col.setTsType("boolean");
        col.setComponentType("switch");
        col.setInputType("switch");
        col.setJavaDefaultValue("true");
        col.setTsDefaultValue("false");
        addNotNullValidator(col);
        addColumnAnnotation(col);
    }

    private void handleDate(CodeGenColumn col) {
        col.setJavaType("LocalDate");
        col.setTsType("string");
        col.setComponentType("date-picker");
        col.setInputType("date");
        col.setDateType("date");
        col.setDateValueFormat("YYYY-MM-DD");
        col.setJavaDefaultValue("LocalDate.now(java.time.ZoneId.systemDefault())");
        col.setTsDefaultValue(escape("2026-01-01"));
        col.getImports().add("java.time.LocalDate");
        addNotNullValidator(col);
        addColumnAnnotation(col);
    }

    private void handleDateTime(CodeGenColumn col) {
        col.setJavaType("LocalDateTime");
        col.setTsType("string");
        col.setComponentType("date-picker");
        col.setInputType("datetime");
        col.setDateType("datetime");
        col.setDateValueFormat("YYYY-MM-DD HH:mm:ss");
        col.setJavaDefaultValue("LocalDateTime.now(java.time.ZoneId.systemDefault())");
        col.setTsDefaultValue(escape("2026-01-01 00:00:00"));
        col.getImports().add("java.time.LocalDateTime");
        addNotNullValidator(col);
        addColumnAnnotation(col);
    }

    private void handleEnum(CodeGenColumn col, MetaColumn meta) {
        col.setJavaType("String");
        col.setTsType("string");
        col.setComponentType("select");
        col.setInputType("select");
        col.setLikeSearch(true);
        col.setKeywordSearchable(true);
        int len = defaultLength(col.getLength(), 50);
        col.setLength(len);

        if (meta.getDictCode() != null && !meta.getDictCode().isEmpty()) {
            col.setDictCode(meta.getDictCode());
            col.setHasDict(true);
        }

        List<OptionItem> options = meta.getOptions();
        String defaultValue = "A";
        if (options != null && !options.isEmpty() && options.get(0).getValue() != null) {
            defaultValue = String.valueOf(options.get(0).getValue());
        }
        col.setJavaDefaultValue(escape(defaultValue));
        col.setTsDefaultValue(escape(defaultValue));
        if (col.isRequired()) {
            col.getValidatorAnnotations().add("@NotBlank(message = \"" +
                    com.lesofn.archforge.meta.table.api.codegen.CodeGenModelFactory.escapeJavaString(col.getColumnName()) +
                    "不能为空\")");
            col.getValidatorImports().add("jakarta.validation.constraints.NotBlank");
        }
        addColumnAnnotation(col);
    }

    private void handleJson(CodeGenColumn col) {
        col.setJavaType("String");
        col.setTsType("string");
        col.setComponentType("input");
        col.setInputType("textarea");
        col.setJavaDefaultValue(escape("{}"));
        col.setTsDefaultValue(escape("{}"));
        col.getJpaAnnotations().add("@Type(JsonbStringUserType.class)");
        col.getJpaAnnotations().add(buildJsonbColumnAnnotation(col));
        col.getJpaImports().add("com.lesofn.archforge.common.repository.converter.JsonbStringUserType");
        col.getJpaImports().add("org.hibernate.annotations.Type");
        if (col.isRequired()) {
            col.getValidatorAnnotations().add("@NotBlank(message = \"" +
                    com.lesofn.archforge.meta.table.api.codegen.CodeGenModelFactory.escapeJavaString(col.getColumnName()) +
                    "不能为空\")");
            col.getValidatorImports().add("jakarta.validation.constraints.NotBlank");
        }
    }

    private void handleFile(CodeGenColumn col, MetaColumn meta) {
        col.setJavaType("Long");
        col.setTsType("number");
        col.setComponentType("upload");
        col.setInputType("file");
        col.setFileSizeLimit(meta.getLength());
        col.setJavaDefaultValue("1L");
        col.setTsDefaultValue("null");
        col.setFile(true);
        col.setInteger(true);
        addNotNullValidator(col);
        addColumnAnnotation(col);
    }

    private void handleImage(CodeGenColumn col, MetaColumn meta) {
        col.setJavaType("Long");
        col.setTsType("number");
        col.setComponentType("upload");
        col.setInputType("image");
        col.setFileSizeLimit(meta.getLength());
        col.setJavaDefaultValue("1L");
        col.setTsDefaultValue("null");
        col.setImage(true);
        col.setInteger(true);
        addNotNullValidator(col);
        addColumnAnnotation(col);
    }

    private void handleMultiImage(CodeGenColumn col, MetaColumn meta) {
        col.setJavaType("String");
        col.setTsType("number[]");
        col.setComponentType("upload");
        col.setInputType("multi-image");
        col.setMultiImage(true);
        col.setFileSizeLimit(meta.getLength());
        col.setJavaDefaultValue(escape("[]"));
        col.setTsDefaultValue("[]");
        col.getJpaAnnotations().add("@Type(JsonbStringUserType.class)");
        col.getJpaAnnotations().add(buildJsonbColumnAnnotation(col));
        col.getJpaImports().add("com.lesofn.archforge.common.repository.converter.JsonbStringUserType");
        col.getJpaImports().add("org.hibernate.annotations.Type");
        col.setSearchType(resolveSearchType(meta, "EXACT"));
        if (col.isRequired()) {
            col.getValidatorAnnotations().add("@NotBlank(message = \"" +
                    com.lesofn.archforge.meta.table.api.codegen.CodeGenModelFactory.escapeJavaString(col.getColumnName()) +
                    "不能为空\")");
            col.getValidatorImports().add("jakarta.validation.constraints.NotBlank");
        }
    }

    private void handleUuid(CodeGenColumn col) {
        col.setJavaType("UUID");
        col.setTsType("string");
        col.setComponentType("input");
        col.setInputType("text");
        col.setJavaDefaultValue("UUID.randomUUID()");
        col.setTsDefaultValue(escape("00000000-0000-0000-0000-000000000000"));
        col.getImports().add("java.util.UUID");
        col.getJpaAnnotations().add("@JdbcTypeCode(SqlTypes.UUID)");
        addColumnAnnotation(col);
        col.getJpaImports().add("org.hibernate.annotations.JdbcTypeCode");
        col.getJpaImports().add("org.hibernate.type.SqlTypes");
        if (col.isRequired()) {
            col.getValidatorAnnotations().add("@NotNull(message = \"" +
                    com.lesofn.archforge.meta.table.api.codegen.CodeGenModelFactory.escapeJavaString(col.getColumnName()) +
                    "不能为空\")");
            col.getValidatorImports().add("jakarta.validation.constraints.NotNull");
        }
    }

    private void handleTimestampTz(CodeGenColumn col) {
        col.setJavaType("OffsetDateTime");
        col.setTsType("string");
        col.setComponentType("date-picker");
        col.setInputType("datetime");
        col.setDateType("datetime");
        col.setDateValueFormat("YYYY-MM-DDTHH:mm:ssZ");
        col.setJavaDefaultValue("OffsetDateTime.now(java.time.ZoneId.systemDefault())");
        col.setTsDefaultValue(escape("2026-01-01T00:00:00+00:00"));
        col.getImports().add("java.time.OffsetDateTime");
        col.getJpaAnnotations().add("@JdbcTypeCode(SqlTypes.TIMESTAMP_WITH_TIMEZONE)");
        addColumnAnnotation(col);
        col.getJpaImports().add("org.hibernate.annotations.JdbcTypeCode");
        col.getJpaImports().add("org.hibernate.type.SqlTypes");
        if (col.isRequired()) {
            col.getValidatorAnnotations().add("@NotNull(message = \"" +
                    com.lesofn.archforge.meta.table.api.codegen.CodeGenModelFactory.escapeJavaString(col.getColumnName()) +
                    "不能为空\")");
            col.getValidatorImports().add("jakarta.validation.constraints.NotNull");
        }
    }

    private void handleArray(CodeGenColumn col, MetaColumn meta) {
        String elementType = meta.getArrayElementType() == null ? "STRING"
                : meta.getArrayElementType().toUpperCase(Locale.ROOT);
        col.setArrayElementType(elementType);
        col.setTsType("string[]");
        col.setComponentType("select");
        col.setInputType("array");
        switch (elementType) {
            case "INTEGER" -> {
                col.setJavaType("Long[]");
                col.setJavaDefaultValue("new Long[]{1L, 2L}");
            }
            case "DECIMAL" -> {
                col.setJavaType("BigDecimal[]");
                col.setJavaDefaultValue("new BigDecimal[]{new BigDecimal(\"1.00\"), new BigDecimal(\"2.00\")}");
                col.getImports().add("java.math.BigDecimal");
            }
            case "BOOLEAN" -> {
                col.setJavaType("Boolean[]");
                col.setJavaDefaultValue("new Boolean[]{true, false}");
            }
            default -> {
                col.setJavaType("String[]");
                col.setJavaDefaultValue("new String[]{\"a\", \"b\"}");
            }
        }
        col.setTsDefaultValue("[]");
        col.getJpaAnnotations().add("@JdbcTypeCode(SqlTypes.ARRAY)");
        addColumnAnnotation(col);
        col.getJpaImports().add("org.hibernate.annotations.JdbcTypeCode");
        col.getJpaImports().add("org.hibernate.type.SqlTypes");
        if (col.isRequired()) {
            col.getValidatorAnnotations().add("@NotNull(message = \"" +
                    com.lesofn.archforge.meta.table.api.codegen.CodeGenModelFactory.escapeJavaString(col.getColumnName()) +
                    "不能为空\")");
            col.getValidatorImports().add("jakarta.validation.constraints.NotNull");
        }
    }

    private void handleGeo(CodeGenColumn col) {
        col.setJavaType("String");
        col.setTsType("string");
        col.setComponentType("input");
        col.setInputType("textarea");
        col.setJavaDefaultValue(escape("{\"type\":\"Point\",\"coordinates\":[0,0]}"));
        col.setTsDefaultValue(escape("{\"type\":\"Point\",\"coordinates\":[0,0]}"));
        col.getJpaAnnotations().add("@Type(JsonbStringUserType.class)");
        col.getJpaAnnotations().add(buildJsonbColumnAnnotation(col));
        col.getJpaImports().add("com.lesofn.archforge.common.repository.converter.JsonbStringUserType");
        col.getJpaImports().add("org.hibernate.annotations.Type");
        if (col.isRequired()) {
            col.getValidatorAnnotations().add("@NotBlank(message = \"" +
                    com.lesofn.archforge.meta.table.api.codegen.CodeGenModelFactory.escapeJavaString(col.getColumnName()) +
                    "不能为空\")");
            col.getValidatorImports().add("jakarta.validation.constraints.NotBlank");
        }
    }

    private void handleReference(CodeGenColumn col) {
        col.setJavaType("Long");
        col.setTsType("number");
        col.setComponentType("input-number");
        col.setInputType("number");
        col.setJavaDefaultValue("1L");
        col.setTsDefaultValue("0");
        col.setReference(true);
        col.setLikeSearch(false);
        col.setKeywordSearchable(false);
        addNotNullValidator(col);
        addColumnAnnotation(col);
    }

    private void addStringValidators(CodeGenColumn col, int len) {
        if (col.isRequired()) {
            col.getValidatorAnnotations().add("@NotBlank(message = \"" +
                    com.lesofn.archforge.meta.table.api.codegen.CodeGenModelFactory.escapeJavaString(col.getColumnName()) +
                    "不能为空\")");
            col.getValidatorAnnotations().add("@Size(max = " + len + ", message = \"" +
                    com.lesofn.archforge.meta.table.api.codegen.CodeGenModelFactory.escapeJavaString(col.getColumnName()) +
                    "长度不能超过" + len +
                    "\")");
            col.getValidatorImports().add("jakarta.validation.constraints.NotBlank");
            col.getValidatorImports().add("jakarta.validation.constraints.Size");
        }
    }

    private void addNotNullValidator(CodeGenColumn col) {
        if (col.isRequired()) {
            col.getValidatorAnnotations().add("@NotNull(message = \"" +
                    com.lesofn.archforge.meta.table.api.codegen.CodeGenModelFactory.escapeJavaString(col.getColumnName()) +
                    "不能为空\")");
            col.getValidatorImports().add("jakarta.validation.constraints.NotNull");
        }
    }

    private void addColumnAnnotation(CodeGenColumn col) {
        String anno = buildColumnAnnotation(col);
        if (anno != null) {
            col.getJpaAnnotations().add(anno);
        }
    }

    private @Nullable String buildColumnAnnotation(CodeGenColumn col) {
        List<String> attrs = new ArrayList<>();
        if (col.getColumnCode() != null && !col.getColumnCode().isEmpty()) {
            attrs.add("name = \"" + col.getColumnCode() + "\"");
        }
        if (!col.isNullable()) {
            attrs.add("nullable = false");
        }
        if (col.isUnique()) {
            attrs.add("unique = true");
        }
        if (col.isString() || col.isText() || col.isEnum()) {
            Integer length = col.getLength();
            if (length != null && length > 0) {
                attrs.add("length = " + length);
            }
        }
        if (col.isDecimal()) {
            if (col.getPrecision() != null) {
                attrs.add("precision = " + col.getPrecision());
            }
            if (col.getScale() != null) {
                attrs.add("scale = " + col.getScale());
            }
        }
        if (attrs.isEmpty()) {
            return null;
        }
        return "@Column(" + String.join(", ", attrs) + ")";
    }

    private String buildJsonbColumnAnnotation(CodeGenColumn col) {
        List<String> attrs = new ArrayList<>();
        if (col.getColumnCode() != null && !col.getColumnCode().isEmpty()) {
            attrs.add("name = \"" + col.getColumnCode() + "\"");
        }
        if (!col.isNullable()) {
            attrs.add("nullable = false");
        }
        attrs.add("columnDefinition = \"jsonb\"");
        return "@Column(" + String.join(", ", attrs) + ")";
    }

    private String buildSearchCondition(CodeGenColumn col) {
        String getter = "request.get" + cap(col.getFieldName()) + "()";
        if (col.isRangeSearch()) {
            String start = "request.get" + cap(col.getFieldName()) + "Start()";
            String end = "request.get" + cap(col.getFieldName()) + "End()";
            return start + " != null || " + end + " != null";
        }
        if (col.isArray()) {
            return getter + " != null && " + getter + ".length > 0";
        }
        if ("String".equals(col.getJavaType())) {
            return "StringUtils.hasText(" + getter + ")";
        }
        return getter + " != null";
    }

    private @Nullable String buildSearchPredicate(CodeGenColumn col) {
        String field = col.getFieldName();
        String getter = "request.get" + cap(field) + "()";
        String rootGet = "root.get(\"" + field + "\")";
        if (col.isRangeSearch()) {
            String start = "request.get" + cap(field) + "Start()";
            String end = "request.get" + cap(field) + "End()";
            return "cb.and(" + start + " != null ? cb.greaterThanOrEqualTo(" + rootGet + ", " + start +
                    ") : cb.conjunction(), " + end + " != null ? cb.lessThanOrEqualTo(" + rootGet + ", " + end +
                    ") : cb.conjunction())";
        }
        if (col.isLikeSearch()) {
            return "cb.like(" + rootGet + ", \"%\" + escapeLike(" + getter + ") + \"%\", '!')";
        }
        return "cb.equal(" + rootGet + ", " + getter + ")";
    }

    private @Nullable String buildKeywordPredicate(CodeGenColumn col) {
        if (!col.isKeywordSearchable()) {
            return null;
        }
        return "cb.like(root.get(\"" + col.getFieldName() + "\"), \"%\" + escapeLike(request.getKeyword()) + \"%\", '!')";
    }

    private String cap(String name) {
        if (name == null || name.isEmpty()) {
            return name;
        }
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    private int defaultLength(@Nullable Integer value, int fallback) {
        return value != null && value > 0 ? value : fallback;
    }

    private int defaultInt(Integer value, int fallback) {
        return value != null ? value : fallback;
    }

    private String escape(String value) {
        return "\"" + com.lesofn.archforge.meta.table.api.codegen.CodeGenModelFactory.escapeJavaString(value) + "\"";
    }

    private String resolveSearchType(MetaColumn meta, String defaultType) {
        if (meta.getSearchType() != null && !meta.getSearchType().isEmpty()) {
            return meta.getSearchType().toUpperCase(Locale.ROOT);
        }
        return defaultType;
    }

    private String defaultSearchType(MetaColumnType type) {
        return switch (type) {
            case STRING, TEXT, ENUM -> "LIKE";
            default -> "EXACT";
        };
    }
}
