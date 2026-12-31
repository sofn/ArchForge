package com.lesofn.archforge.meta.table.internal.validator;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lesofn.archforge.meta.table.internal.dao.MetaColumnRepository;
import com.lesofn.archforge.meta.table.internal.dao.MetaTableRepository;
import com.lesofn.archforge.meta.table.api.domain.MetaColumn;
import com.lesofn.archforge.meta.table.api.domain.MetaColumnType;
import com.lesofn.archforge.meta.table.api.domain.MetaTable;
import com.lesofn.archforge.meta.table.api.domain.OptionItem;
import com.lesofn.archforge.meta.table.api.errors.MetaTableErrorCode;
import com.lesofn.archforge.meta.table.api.errors.MetaTableException;
import com.lesofn.archforge.common.error.manager.ErrorInfo;
import com.lesofn.archforge.meta.table.api.service.DictionaryProvider;
import com.lesofn.archforge.meta.table.internal.datascope.MetaDataScopeFilter;
import com.lesofn.archforge.meta.table.internal.util.DisplayExpression;
import com.lesofn.archforge.meta.table.internal.util.SqlIdentifier;
import java.math.BigDecimal;
import java.sql.Array;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.postgresql.util.PGobject;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 元表格定义与数据校验器。
 */
@Component
public class MetaTableValidator {

    private DictionaryProvider dictionaryProvider;
    private NamedParameterJdbcTemplate jdbcTemplate;
    private MetaTableRepository metaTableRepository;
    private MetaColumnRepository metaColumnRepository;
    private MetaDataScopeFilter dataScopeFilter;

    @Autowired(required = false)
    public void setDictionaryProvider(DictionaryProvider dictionaryProvider) { this.dictionaryProvider = dictionaryProvider; }

    @Autowired(required = false)
    public void setDataScopeFilter(MetaDataScopeFilter dataScopeFilter) { this.dataScopeFilter = dataScopeFilter; }

    @Autowired(required = false)
    public void setJdbcTemplate(@Qualifier("metaTableJdbcTemplate") NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Autowired(required = false)
    public void setMetaTableRepository(MetaTableRepository metaTableRepository) {
        this.metaTableRepository = metaTableRepository;
    }

    @Autowired(required = false)
    public void setMetaColumnRepository(MetaColumnRepository metaColumnRepository) {
        this.metaColumnRepository = metaColumnRepository;
    }

    private static final int MAX_DEFAULT_DECIMAL_DIGITS = 100;

    /** PostgreSQL identifiers are capped at 63 bytes; REFERENCE queries add an 8-char {@code _display} alias. */
    public static final int MAX_REFERENCE_CODE_LENGTH = 63 - "_display".length();

    /** System/audit keys that SQL builders never bind from caller input and silently ignore. */
    public static final Set<String> IGNORED_SYSTEM_KEYS = Set.of(
            "id", "creator_id", "create_time", "updater_id", "update_time", "deleted");

    /** PostgreSQL limits: {@code varchar(n)} ≤ 10485760, {@code numeric(p, s)} p ≤ 1000. The DDL defaults apply ≤ 0. */
    private static final int MAX_VARCHAR_LENGTH = 10_485_760;
    private static final int MAX_NUMERIC_PRECISION = 1000;
    private static final int DEFAULT_NUMERIC_PRECISION = 18;
    /** Element types the DDL resolver knows — anything else used to become TEXT[] without a word. */
    private static final Set<String> ARRAY_ELEMENT_TYPES = Set.of("STRING", "INTEGER", "DECIMAL", "BOOLEAN");
    private static final Set<String> TYPED_ARRAY_ELEMENTS = Set.of("INTEGER", "DECIMAL", "BOOLEAN");
    private static final DateTimeFormatter TIMESTAMPTZ_FORMATTER = new java.time.format.DateTimeFormatterBuilder()
            .appendPattern("yyyy-MM-dd")
            .optionalStart().appendLiteral('T').optionalEnd()
            .optionalStart().appendLiteral(' ').optionalEnd()
            .appendPattern("HH:mm:ss")
            .appendFraction(java.time.temporal.ChronoField.NANO_OF_SECOND, 0, 9, true)
            .optionalStart().appendLiteral(' ').optionalEnd()
            .appendPattern("[XXXXX][XXXX][XXX][XX][X]")
            .toFormatter(Locale.ROOT);
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper()
            .enable(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    /** 校验表定义与字段定义。 */
    public void validate(MetaTable table, List<MetaColumn> columns) {
        if (table == null || table.getTableCode() == null || table.getTableCode().isEmpty()) {
            throw new MetaTableException(MetaTableErrorCode.META_TABLE_CODE_INVALID);
        }
        SqlIdentifier.validateTableCode(table.getTableCode());
        SqlIdentifier.validatePhysicalTableName(table.getTablePrefix(), table.getTableCode());

        if (columns == null || columns.isEmpty()) {
            throw new MetaTableException(MetaTableErrorCode.META_COLUMN_TYPE_INVALID, "至少需要定义一个字段");
        }

        Set<String> columnCodes = new HashSet<>();
        Set<String> groupNames = new HashSet<>();
        for (MetaColumn column : columns) {
            if (column.getColumnCode() == null || column.getColumnCode().isEmpty()) {
                throw new MetaTableException(MetaTableErrorCode.META_COLUMN_CODE_INVALID);
            }
            SqlIdentifier.validateColumnCode(column.getColumnCode());
            if (!columnCodes.add(column.getColumnCode())) {
                throw new MetaTableException(MetaTableErrorCode.META_COLUMN_CODE_INVALID, "字段编码重复: " + column.getColumnCode());
            }
            if (column.getDataType() == null) {
                throw new MetaTableException(MetaTableErrorCode.META_COLUMN_TYPE_INVALID);
            }
            validateColumnConfig(column);
            validateIndexGroup(column, columns, groupNames);
        }
        validateReferenceTargets(table, columns);
    }

    /** 校验数据行值：未知键与隐藏字段拒绝，系统审计键和关联显示别名静默忽略。 */
    public void validateValues(Map<String, Object> row, List<MetaColumn> columns, boolean insert) {
        validateInputKeys(row, columns);
        validateFieldValues(row, columns, insert);
    }

    /** Validates caller keys before checking the effective row, which may contain trusted owner defaults. */
    public void validateInsertWithDefaults(Map<String, Object> input, Map<String, Object> effectiveRow,
            List<MetaColumn> columns) {
        validateInputKeys(input, columns);
        validateFieldValues(effectiveRow, columns, true);
    }

    private void validateInputKeys(Map<String, Object> row, List<MetaColumn> columns) {
        Set<String> knownCodes = columns.stream().map(MetaColumn::getColumnCode).collect(Collectors.toSet());
        for (String key : row.keySet()) {
            if (IGNORED_SYSTEM_KEYS.contains(key)) {
                continue;
            }
            MetaColumn target = columns.stream().filter(c -> c.getColumnCode().equals(key)).findFirst().orElse(null);
            if (target == null && key.endsWith("_display") && knownCodes.contains(key.substring(0, key.length() - "_display"
                    .length()))) {
                continue;
            }
            if (target == null) {
                throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, "未知字段 " + key);
            }
            if (target.isHiddenColumn()) {
                throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, "字段 " + key + " 已隐藏，不允许写入");
            }
        }
    }

    private void validateFieldValues(Map<String, Object> row, List<MetaColumn> columns, boolean insert) {
        for (MetaColumn column : columns) {
            if (column.isHiddenColumn() && !row.containsKey(column.getColumnCode())) {
                continue;
            }
            Object value = row.get(column.getColumnCode());
            boolean provided = row.containsKey(column.getColumnCode());
            if (Boolean.TRUE.equals(column.getRequired()) && (insert || provided) && isEmpty(value)) {
                throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, column.getColumnName() + " 不能为空");
            }
            if (value == null) {
                continue;
            }
            validateValue(column, value);
        }
    }

    private void validateColumnConfig(MetaColumn column) {
        MetaColumnType type = column.getDataType();
        validateDefaultValue(column);
        String elementType = type == MetaColumnType.ARRAY && column.getArrayElementType() != null ? column
                .getArrayElementType().toUpperCase(Locale.ROOT) : null;
        if (type == MetaColumnType.STRING || type == MetaColumnType.ENUM || (type == MetaColumnType.ARRAY &&
                (elementType == null || "STRING".equals(elementType)))) {
            validateLength(column);
        }
        if (type == MetaColumnType.DECIMAL || "DECIMAL".equals(elementType)) {
            validatePrecisionAndScale(column);
        }
        if (type == MetaColumnType.ENUM && (column.getDictCode() == null || column.getDictCode().isEmpty())) {
            throw new MetaTableException(MetaTableErrorCode.META_COLUMN_TYPE_INVALID, "枚举类型必须选择字典");
        }
        if (type == MetaColumnType.REFERENCE) {
            if (column.getColumnCode() != null && column.getColumnCode().length() > MAX_REFERENCE_CODE_LENGTH) {
                throw new MetaTableException(MetaTableErrorCode.META_REFERENCE_CONFIG_INVALID, "字段 " + column.getColumnCode() +
                        " 编码长度不能超过 " + MAX_REFERENCE_CODE_LENGTH +
                        " 个字符（需预留 _display 后缀）");
            }
            if (column.getReferenceTable() == null || column.getReferenceTable().isEmpty()) {
                throw new MetaTableException(MetaTableErrorCode.META_REFERENCE_CONFIG_INVALID, "关联类型必须填写被关联表");
            }
            if (column.getReferenceColumn() == null || column.getReferenceColumn().isEmpty()) {
                column.setReferenceColumn("id");
            }
            if (column.getDisplayExpression() == null || column.getDisplayExpression().isEmpty()) {
                throw new MetaTableException(MetaTableErrorCode.META_REFERENCE_CONFIG_INVALID, "关联类型必须填写显示表达式");
            }
            validateDisplayExpression(column.getDisplayExpression());
        }
        if (type == MetaColumnType.ARRAY && (column.getArrayElementType() == null || column.getArrayElementType().isEmpty())) {
            throw typeInvalid("ARRAY 类型必须配置元素类型");
        }
        if (elementType != null && !ARRAY_ELEMENT_TYPES.contains(elementType)) {
            throw typeInvalid("ARRAY 元素类型只能是 " +
                    ARRAY_ELEMENT_TYPES.stream().sorted().toList() + "：" + column.getArrayElementType());
        }
        if (column.getSearchType() != null && !column.getSearchType().isEmpty()) {
            Set<String> validSearchTypes = Set.of("EXACT", "LIKE", "RANGE");
            if (!validSearchTypes.contains(column.getSearchType().toUpperCase(Locale.ROOT))) {
                throw typeInvalid("不支持的搜索方式: " + column.getSearchType());
            }
        }
        if (column.getIndexType() != null && !column.getIndexType().isEmpty()) {
            Set<String> validTypes = Set.of("BTREE", "GIN", "GIST", "FULLTEXT");
            String normalizedIndexType = column.getIndexType().toUpperCase(Locale.ROOT);
            if (!validTypes.contains(normalizedIndexType)) {
                throw typeInvalid("不支持的索引类型: " + column.getIndexType());
            }
            if (Boolean.TRUE.equals(column.getUnique()) && !"BTREE".equals(normalizedIndexType)) {
                throw typeInvalid("唯一索引仅支持 BTREE，不能与 " + normalizedIndexType + " 组合");
            }
        }
    }

    /**
     * 默认值会被拼进 DDL。带引号的分支由 ColumnTypeResolver 转义；不带引号的分支（整数/小数/文件/关联、
     * 数组数值与布尔元素）必须在落库前就按类型解析，非法值直接拒绝，而不是等到执行 DDL。
     */
    private void validateDefaultValue(MetaColumn column) {
        String value = column.getDefaultValue();
        if (value == null || value.isEmpty()) {
            return;
        }
        try {
            switch (column.getDataType()) {
                case INTEGER, FILE, IMAGE, REFERENCE -> Long.parseLong(value.trim());
                case DECIMAL -> validateDecimalBounds(new BigDecimal(value.trim()));
                case ARRAY -> {
                    String elementType = column.getArrayElementType() == null ? "STRING"
                            : column.getArrayElementType().toUpperCase(Locale.ROOT);
                    if (TYPED_ARRAY_ELEMENTS.contains(elementType)) {
                        validateArray(column, value);
                    }
                }
                default -> {
                    // 带引号的分支：由 ColumnTypeResolver 双写单引号，无需在此限制格式
                }
            }
        } catch (IllegalArgumentException e) {
            throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, "字段 " + column.getColumnCode() +
                    " 的默认值与类型 " + column.getDataType() + " 不匹配");
        }
    }

    private static void validateLength(MetaColumn column) {
        Integer length = column.getLength();
        if (length != null && length > MAX_VARCHAR_LENGTH) {
            throw new MetaTableException(MetaTableErrorCode.META_COLUMN_TYPE_INVALID, "字段 " + column.getColumnCode() +
                    " 的长度不能超过 " + MAX_VARCHAR_LENGTH);
        }
    }

    private static void validatePrecisionAndScale(MetaColumn column) {
        Integer precision = column.getPrecision();
        if (precision != null && precision > MAX_NUMERIC_PRECISION) {
            throw new MetaTableException(MetaTableErrorCode.META_COLUMN_TYPE_INVALID, "字段 " + column.getColumnCode() +
                    " 的精度不能超过 " + MAX_NUMERIC_PRECISION);
        }
        Integer scale = column.getScale();
        int effectivePrecision = precision == null || precision <= 0 ? DEFAULT_NUMERIC_PRECISION : precision;
        int effectiveScale = scale == null ? 2 : scale;
        if (effectiveScale < 0 || effectiveScale > effectivePrecision) {
            throw new MetaTableException(MetaTableErrorCode.META_COLUMN_TYPE_INVALID, "精度必须大于等于小数位数，且小数位数不能为负");
        }
    }

    /** 显示表达式走白名单文法（见 {@link DisplayExpression}），运行期渲染用的是同一份解析。 */
    private void validateDisplayExpression(String expression) {
        DisplayExpression.render(expression, "ref");
    }

    private static final Set<MetaColumnType> REFERENCE_COMPATIBLE_TYPES = Set.of(
            MetaColumnType.INTEGER, MetaColumnType.FILE, MetaColumnType.IMAGE, MetaColumnType.REFERENCE);

    private void validateReferenceTargets(MetaTable table, List<MetaColumn> columns) {
        boolean hasReference = columns.stream().anyMatch(c -> c.getDataType() == MetaColumnType.REFERENCE);
        if (!hasReference) {
            return;
        }
        if (metaTableRepository == null || metaColumnRepository == null) {
            throw new MetaTableException(MetaTableErrorCode.META_COLUMN_TYPE_INVALID, "关联字段校验服务未初始化");
        }
        for (MetaColumn column : columns) {
            if (column.getDataType() != MetaColumnType.REFERENCE) {
                continue;
            }
            String refTable = column.getReferenceTable();
            String refColumn = column.getReferenceColumn() == null ? "id" : column.getReferenceColumn();
            boolean selfReference = table != null && refTable != null && refTable.equals(table.physicalTableName());
            // 只能关联本表或已登记的元表格：以前指向 id 就放行任意物理表（sys_user + ref.password 可读出口令哈希）
            MetaTable referenced = selfReference || refTable == null ? null
                    : metaTableRepository.findAllByDeletedFalse()
                            .stream()
                            .filter(t -> refTable.equals(t.physicalTableName()))
                            .findFirst()
                            .orElse(null);
            if (!selfReference && referenced == null) {
                throw typeInvalid("关联表必须是本表或已登记的元表格: " + refTable);
            }
            MetaColumn target;
            if (selfReference) {
                target = columns.stream()
                        .filter(c -> c.getColumnCode().equals(refColumn))
                        .findFirst()
                        .orElse(null);
            } else {
                target = metaColumnRepository.findByTableIdAndDeletedFalseOrderBySortAsc(java.util.Objects.requireNonNull(
                        java.util.Objects.requireNonNull(referenced).getId())).stream()
                        .filter(c -> c.getColumnCode().equals(refColumn))
                        .findFirst()
                        .orElse(null);
            }
            boolean primaryKeyRef = "id".equals(refColumn);
            if (target == null && !primaryKeyRef) {
                throw new MetaTableException(MetaTableErrorCode.META_REFERENCE_CONFIG_INVALID, "关联字段不存在于被关联表元数据中: " + refTable +
                        "." + refColumn);
            }
            if (target != null && !Boolean.TRUE.equals(target.getUnique())) {
                throw new MetaTableException(MetaTableErrorCode.META_REFERENCE_CONFIG_INVALID, "关联字段必须唯一，否则关联查询会产生重复行: " +
                        refTable + "." + refColumn);
            }
            if (target != null && !REFERENCE_COMPATIBLE_TYPES.contains(target.getDataType())) {
                throw new MetaTableException(MetaTableErrorCode.META_REFERENCE_CONFIG_INVALID, "关联目标列必须为整数兼容类型（BIGINT）: " +
                        refTable + "." + refColumn);
            }
        }
    }

    private void validateIndexGroup(MetaColumn column, List<MetaColumn> columns, Set<String> groupNames) {
        String group = column.getIndexGroup();
        if (group == null || group.isEmpty()) {
            return;
        }
        if (!isIndexEnabled(column)) {
            throw new MetaTableException(MetaTableErrorCode.META_COLUMN_TYPE_INVALID, "字段 " + column.getColumnCode() +
                    " 加入索引组但未启用索引");
        }
        if (!groupNames.add(group)) {
            return;
        }
        List<MetaColumn> members = columns.stream()
                .filter(c -> group.equals(c.getIndexGroup()))
                .toList();
        String indexType = null;
        for (MetaColumn member : members) {
            String memberType = member.getIndexType();
            if (memberType == null || memberType.isEmpty()) {
                memberType = "BTREE";
            }
            if (indexType == null) {
                indexType = memberType;
            } else if (!indexType.equalsIgnoreCase(memberType)) {
                throw new MetaTableException(MetaTableErrorCode.META_COLUMN_TYPE_INVALID, "索引组 " + group + " 内的字段索引类型必须一致");
            }
        }
    }

    private boolean isIndexEnabled(MetaColumn column) {
        return Boolean.TRUE.equals(column.getUnique()) || Boolean.TRUE.equals(column.getIndex());
    }

    private void validateValue(MetaColumn column, Object value) {
        MetaColumnType type = column.getDataType();
        try {
            switch (type) {
                case STRING, TEXT -> validateString(column, value);
                case FILE, IMAGE -> validateFileReference(column, value);
                case MULTI_IMAGE -> validateMultiImage(value);
                case ENUM -> validateEnum(column, value);
                case INTEGER -> parseLong(value);
                case REFERENCE -> validateReferenceValue(column, value);
                case DECIMAL -> new BigDecimal(value.toString());
                case BOOLEAN -> parseBoolean(value);
                case DATE -> LocalDate.parse(value.toString());
                case DATETIME -> LocalDateTime.parse(value.toString().replace(' ', 'T'));
                case UUID -> UUID.fromString(value.toString());
                case TIMESTAMPTZ -> parseTimestampTz(value.toString());
                case JSON -> validateJson(value);
                case GEO -> validateGeo(value);
                case ARRAY -> validateArray(column, value);
            }
        } catch (DateTimeParseException | IllegalArgumentException | ArithmeticException e) {
            throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, column.getColumnName() + " 格式错误: " +
                    value);
        }
    }

    private void validateString(MetaColumn column, Object value) {
        String str = value.toString();
        Integer maxLength = column.getLength();
        if (maxLength != null && maxLength > 0 && str.length() > maxLength) {
            throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, column.getColumnName() + " 超过最大长度 " +
                    maxLength);
        }
    }

    private void validateFileReference(MetaColumn column, Object value) {
        if (value instanceof String str && str.isBlank()) {
            throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, column.getColumnName() + " 文件引用不能为空");
        }
        try {
            parseLong(value);
        } catch (IllegalArgumentException | ArithmeticException e) {
            throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, column.getColumnName() +
                    " 文件引用必须是 fileId");
        }
    }

    private void validateMultiImage(Object value) {
        if (value instanceof Collection<?> collection) {
            for (Object item : collection) {
                if (item == null || (item instanceof String s && s.isBlank()) || item instanceof Map<?, ?> ||
                        item instanceof Collection<?>) {
                    throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, "多图片元素必须为非空 fileId 或图片地址");
                }
            }
            return;
        }
        String str = value.toString().trim();
        if (str.isEmpty()) {
            throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, "多图片不能为空");
        }
        try {
            JsonNode node = OBJECT_MAPPER.readTree(str);
            if (!node.isArray()) {
                throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, "多图片必须是 JSON 数组");
            }
            for (JsonNode child : node) {
                if (child.isNull() || child.isContainerNode() || (child.isTextual() && child.asText().isBlank())) {
                    throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, "多图片元素必须为非空 fileId 或图片地址");
                }
            }
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, "多图片格式错误");
        }
    }

    private void validateEnum(MetaColumn column, Object value) {
        List<OptionItem> items = findDictItems(column);
        if (items == null || items.isEmpty()) {
            // fail closed: a missing or empty dictionary must not turn the column into free text
            throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, column.getColumnName() + " 的字典 " +
                    column.getDictCode() + " 不存在或没有可选值");
        }
        String valueStr = value.toString();
        boolean matched = items.stream()
                .map(OptionItem::getValue)
                .anyMatch(optionValue -> Objects.equals(optionValue, value) || (optionValue != null && Objects.equals(
                        optionValue.toString(), valueStr)));
        if (!matched) {
            throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, column.getColumnName() + " 不是有效枚举值");
        }
    }

    /**
     * Validates a REFERENCE value: target row must exist, not be soft-deleted, and be visible under the
     * caller's data scope on the target meta table. Shared by row CRUD and import.
     */
    public void validateReferenceValue(MetaColumn column, Object value) {
        long id;
        try {
            id = parseLong(value);
        } catch (IllegalArgumentException | ArithmeticException e) {
            throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, column.getColumnName() +
                    " 引用值必须是整数 id: " + value);
        }
        if (jdbcTemplate == null) {
            return;
        }
        String table = column.getReferenceTable();
        String refColumn = column.getReferenceColumn();
        if (table == null || table.isEmpty() || refColumn == null || refColumn.isEmpty()) {
            throw new MetaTableException(MetaTableErrorCode.META_REFERENCE_CONFIG_INVALID, column.getColumnName() + " 关联配置不完整");
        }
        if (SqlIdentifier.isPlatformTableName(table) || !refColumn.matches("[a-z][a-z0-9_]{0,62}")) {
            throw new MetaTableException(MetaTableErrorCode.META_REFERENCE_CONFIG_INVALID, column.getColumnName() +
                    " 不允许关联平台表或非法列");
        }
        MapSqlParameterSource params = new MapSqlParameterSource("id", id);
        MetaTable target = metaTableRepository == null ? null
                : metaTableRepository.findAllByDeletedFalse().stream()
                        .filter(candidate -> candidate.isEnabled() && table.equals(candidate.physicalTableName()))
                        .findFirst().orElse(null);
        if (target == null || target.getId() == null || metaColumnRepository == null) {
            throw new MetaTableException(MetaTableErrorCode.META_REFERENCE_CONFIG_INVALID, column.getColumnName() +
                    " 关联目标未登记或未启用: " + table);
        }
        List<MetaColumn> targetColumns = metaColumnRepository.findByTableIdAndDeletedFalseOrderBySortAsc(
                Objects.requireNonNull(target.getId()));
        String scopeClause = dataScopeFilter == null ? ""
                : dataScopeFilter.buildClause(
                        targetColumns, "ref", params, "refds_");
        String sql = "SELECT COUNT(*) FROM " + SqlIdentifier.quote(table) + " ref WHERE ref." +
                SqlIdentifier.quote(refColumn) + " = :id AND ref.deleted = 0" + scopeClause;
        Integer count = jdbcTemplate.queryForObject(sql, params, Integer.class);
        if (count == null || count == 0) {
            throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, column.getColumnName() +
                    " 引用的记录不存在、已删除或不在数据范围内: " + id);
        }
    }

    private static MetaTableException typeInvalid(String detail) {
        return new MetaTableException(new ErrorInfo(MetaTableErrorCode.META_COLUMN_TYPE_INVALID
                .getCode(), MetaTableErrorCode.META_COLUMN_TYPE_INVALID.getMsg() + "：" + detail));
    }

    private List<OptionItem> findDictItems(MetaColumn column) {
        if (column.getDictCode() == null || column.getDictCode().isEmpty()) {
            return column.getOptions();
        }
        if (dictionaryProvider == null) {
            return column.getOptions();
        }
        List<OptionItem> items = dictionaryProvider.findItems(column.getDictCode());
        // legacy inline options still count when the dictionary has not been created (they are an allow-list too)
        return (items == null || items.isEmpty()) && column.getOptions() != null ? column.getOptions() : items;
    }

    private void validateJson(Object value) {
        if (!(value instanceof String string)) {
            try {
                OBJECT_MAPPER.writeValueAsString(value);
                return;
            } catch (Exception e) {
                throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, "JSON 序列化失败");
            }
        }
        String str = string.trim();
        if (str.isEmpty()) {
            throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, "JSON 不能为空");
        }
        try {
            OBJECT_MAPPER.readTree(str);
        } catch (Exception e) {
            throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, "JSON 格式错误");
        }
    }

    private void validateGeo(Object value) {
        JsonNode node = parseJsonNode(value);
        if (!node.has("lat") || !node.has("lng")) {
            throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, "地理位置必须包含 lat 和 lng");
        }
        if (!node.get("lat").isNumber() || !node.get("lng").isNumber()) {
            throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, "lat 和 lng 必须是数字");
        }
        double lat = node.get("lat").asDouble();
        double lng = node.get("lng").asDouble();
        if (!Double.isFinite(lat) || !Double.isFinite(lng) || lat < -90.0 || lat > 90.0 || lng < -180.0 || lng > 180.0) {
            throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, "经纬度超出有效范围（lat ∈ [-90, 90], lng ∈ [-180, 180]）");
        }
    }

    private static void validateDecimalBounds(BigDecimal decimal) {
        long scale = decimal.scale();
        long integerDigits = (long) decimal.precision() - scale;
        if (scale > MAX_DEFAULT_DECIMAL_DIGITS || scale < -MAX_DEFAULT_DECIMAL_DIGITS ||
                integerDigits > MAX_DEFAULT_DECIMAL_DIGITS) {
            throw new IllegalArgumentException("decimal too long");
        }
    }

    private void validateArray(MetaColumn column, Object value) {
        List<String> elements = parseArrayElements(value);
        String elementType = column.getArrayElementType() == null ? "STRING"
                : column.getArrayElementType().toUpperCase(Locale.ROOT);
        for (String element : elements) {
            switch (elementType) {
                case "INTEGER" -> Long.parseLong(element);
                case "DECIMAL" -> validateDecimalBounds(new BigDecimal(element));
                case "BOOLEAN" -> parseBooleanString(element);
                case "STRING" -> {
                    // 字符串无需额外校验
                }
                default -> throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, "不支持的数组元素类型: " +
                        elementType);
            }
        }
    }

    private JsonNode parseJsonNode(Object value) {
        try {
            if (value instanceof String string) {
                return OBJECT_MAPPER.readTree(string);
            }
            return OBJECT_MAPPER.valueToTree(value);
        } catch (Exception e) {
            throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, "JSON 格式错误: " + value);
        }
    }

    private List<String> parseArrayElements(Object value) {
        if (value instanceof Collection<?> collection) {
            List<String> elements = new ArrayList<>(collection.size());
            for (Object item : collection) {
                if (item == null) {
                    throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, "ARRAY 元素不能为空");
                }
                elements.add(item.toString());
            }
            return elements;
        }
        if (value instanceof String string) {
            String trimmed = string.trim();
            if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
                try {
                    JsonNode node = OBJECT_MAPPER.readTree(trimmed);
                    if (node.isArray()) {
                        List<String> elements = new ArrayList<>(node.size());
                        for (JsonNode child : node) {
                            if (child.isNull() || child.isContainerNode()) {
                                throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, "ARRAY 元素必须为非空标量");
                            }
                            elements.add(child.asText());
                        }
                        return elements;
                    }
                } catch (MetaTableException e) {
                    throw e;
                } catch (Exception ignored) {
                    // 非标准 JSON 缩写（如 [TRUE, 0, false]），回退到逗号拆分
                }
                trimmed = trimmed.substring(1, trimmed.length() - 1).trim();
            }
            if (trimmed.isEmpty()) {
                return List.of();
            }
            return Arrays.stream(trimmed.split(","))
                    .map(s -> {
                        String e = s.trim();
                        if (e.length() >= 2 && e.startsWith("\"") && e.endsWith("\"")) {
                            e = e.substring(1, e.length() - 1);
                        }
                        return e;
                    })
                    .toList();
        }
        throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, "ARRAY 值格式错误: " + value);
    }

    private OffsetDateTime parseTimestampTz(String value) {
        String trimmed = value.trim();
        try {
            return OffsetDateTime.parse(trimmed);
        } catch (DateTimeParseException e) {
            return OffsetDateTime.parse(trimmed, TIMESTAMPTZ_FORMATTER);
        }
    }

    private long parseLong(Object value) {
        if (value instanceof Byte || value instanceof Short || value instanceof Integer || value instanceof Long) {
            return ((Number) value).longValue();
        }
        if (value instanceof java.math.BigInteger bi) {
            return bi.longValueExact();
        }
        if (value instanceof BigDecimal bd) {
            return bd.longValueExact();
        }
        if (value instanceof Double || value instanceof Float) {
            double d = ((Number) value).doubleValue();
            if (!Double.isFinite(d) || d != Math.rint(d)) {
                throw new IllegalArgumentException("Not an exact integer: " + value);
            }
            return BigDecimal.valueOf(d).longValueExact();
        }
        return Long.parseLong(value.toString().trim());
    }

    private boolean parseBoolean(Object value) {
        if (value instanceof Boolean b) {
            return b;
        }
        return parseBooleanString(value.toString());
    }

    private boolean parseBooleanString(String value) {
        String str = value.trim();
        if ("true".equalsIgnoreCase(str) || "1".equals(str)) {
            return true;
        }
        if ("false".equalsIgnoreCase(str) || "0".equals(str)) {
            return false;
        }
        throw new IllegalArgumentException("Invalid boolean value: " + value);
    }

    private boolean isEmpty(@Nullable Object value) {
        if (value == null) {
            return true;
        }
        if (value instanceof String string) {
            return string.isBlank();
        }
        if (value instanceof Collection<?> collection) {
            return collection.isEmpty();
        }
        return false;
    }

    /** 根据字段类型转换值为适合数据库存储的类型。 */
    public @Nullable Object convertValue(MetaColumn column, @Nullable Object value) {
        if (value == null) {
            return null;
        }
        try {
            return switch (column.getDataType()) {
                case STRING, TEXT, ENUM -> value.toString();
                case FILE, IMAGE -> parseLong(value);
                case MULTI_IMAGE -> toPgJsonb(toJsonString(value));
                case INTEGER, REFERENCE -> parseLong(value);
                case DECIMAL -> new BigDecimal(value.toString());
                case BOOLEAN -> parseBoolean(value);
                case DATE -> java.sql.Date.valueOf(LocalDate.parse(value.toString()));
                case DATETIME -> java.sql.Timestamp.valueOf(LocalDateTime.parse(value.toString().replace(' ', 'T')));
                case TIMESTAMPTZ -> parseTimestampTz(value.toString());
                case UUID -> UUID.fromString(value.toString());
                // a List / Map must become JSON text — toString() gave "[a, b]" / "{k=v}", rejected by PostgreSQL
                case JSON, GEO -> toPgJsonb(toJsonString(value));
                case ARRAY -> toPgArray(column, value);
            };
        } catch (MetaTableException e) {
            throw e;
        } catch (DateTimeParseException | IllegalArgumentException | ArithmeticException e) {
            throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, column.getColumnName() + " 值格式不正确: " +
                    value);
        }
    }

    private PGobject toPgJsonb(String value) {
        try {
            PGobject pgObject = new PGobject();
            pgObject.setType("jsonb");
            pgObject.setValue(value);
            return pgObject;
        } catch (Exception e) {
            throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, "JSONB 转换失败: " + value);
        }
    }

    private String toJsonString(Object value) {
        if (value instanceof String string) {
            return string;
        }
        try {
            return OBJECT_MAPPER.writeValueAsString(value);
        } catch (Exception e) {
            throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, "JSON 序列化失败: " + value);
        }
    }

    private PGobject toPgArray(MetaColumn column, Object value) {
        List<String> elements = parseArrayElements(value);
        String elementType = column.getArrayElementType() == null ? "STRING"
                : column.getArrayElementType().toUpperCase(Locale.ROOT);
        String arrayType = switch (elementType) {
            case "INTEGER" -> "bigint[]";
            case "DECIMAL" -> "numeric[]";
            case "BOOLEAN" -> "boolean[]";
            default -> "text[]";
        };
        String arrayValue = buildPgArrayLiteral(elements, elementType);
        try {
            PGobject pgObject = new PGobject();
            pgObject.setType(arrayType);
            pgObject.setValue(arrayValue);
            return pgObject;
        } catch (Exception e) {
            throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, "ARRAY 转换失败: " + value);
        }
    }

    private String buildPgArrayLiteral(List<String> elements, String elementType) {
        if (elements.isEmpty()) {
            return "{}";
        }
        if ("STRING".equalsIgnoreCase(elementType)) {
            return "{" + elements.stream()
                    .map(e -> "\"" + e.replace("\\", "\\\\").replace("\"", "\\\"") + "\"")
                    .collect(Collectors.joining(",")) + "}";
        }
        return "{" + String.join(",", elements) + "}";
    }

    /** 解析日期/时间字符串为显示文本。 */
    public String formatValue(MetaColumn column, @Nullable Object value) {
        if (value == null) {
            return "";
        }
        return switch (column.getDataType()) {
            case DATE, DATETIME, TIMESTAMPTZ -> value.toString();
            case BOOLEAN -> Boolean.TRUE.equals(value) ? "是" : "否";
            case JSON, GEO, MULTI_IMAGE -> formatJsonValue(value);
            case ARRAY -> formatArrayValue(value);
            case FILE, IMAGE -> value.toString();
            case ENUM -> {
                List<OptionItem> items = findDictItems(column);
                if (items == null || items.isEmpty()) {
                    yield value.toString();
                }
                yield items.stream()
                        .filter(o -> {
                            Object optionValue = o.getValue();
                            return Objects.equals(optionValue, value) || (optionValue != null && Objects.equals(optionValue
                                    .toString(), value.toString()));
                        })
                        .findFirst()
                        .map(OptionItem::getLabel)
                        .orElse(value.toString());
            }
            default -> value.toString();
        };
    }

    private String formatJsonValue(Object value) {
        if (value instanceof PGobject pgObject) {
            String pgValue = pgObject.getValue();
            return pgValue != null ? pgValue : "";
        }
        return value.toString();
    }

    private String formatArrayValue(Object value) {
        if (value instanceof PGobject pgObject) {
            String pgValue = pgObject.getValue();
            return pgValue != null ? pgValue : "";
        }
        if (value instanceof List<?> list) {
            return list.toString();
        }
        if (value instanceof Array sqlArray) {
            try {
                Object array = sqlArray.getArray();
                if (array == null) {
                    return "";
                }
                if (array instanceof Object[] array2) {
                    return Arrays.toString(array2);
                }
                return array.toString();
            } catch (SQLException e) {
                throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, "读取数组字段失败");
            }
        }
        return value.toString();
    }
}
