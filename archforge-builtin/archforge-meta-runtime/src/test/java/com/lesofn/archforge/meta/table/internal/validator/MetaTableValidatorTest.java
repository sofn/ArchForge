package com.lesofn.archforge.meta.table.internal.validator;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.lesofn.archforge.common.auth.DataScopeEnum;
import com.lesofn.archforge.meta.table.api.datascope.MetaDataScope;
import com.lesofn.archforge.meta.table.api.datascope.MetaDataScopeProvider;
import com.lesofn.archforge.meta.table.internal.datascope.MetaDataScopeFilter;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import com.lesofn.archforge.meta.table.internal.dao.MetaColumnRepository;
import com.lesofn.archforge.meta.table.internal.dao.MetaTableRepository;
import com.lesofn.archforge.meta.table.api.domain.MetaColumn;
import com.lesofn.archforge.meta.table.api.domain.MetaColumnType;
import com.lesofn.archforge.meta.table.api.domain.MetaTable;
import com.lesofn.archforge.meta.table.api.errors.MetaTableErrorCode;
import com.lesofn.archforge.meta.table.api.errors.MetaTableException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Covers update-path required checks and the REFERENCE fan-out guard. */
class MetaTableValidatorTest {

    @Test
    void hiddenWritableFieldsNeedDefaultsOrNullabilityButServerOwnersRemainValid() {
        MetaColumn hidden = column("secret", MetaColumnType.STRING);
        hidden.setHidden(true);
        hidden.setNullable(false);
        MetaTableException error = assertThrows(MetaTableException.class,
                () -> new MetaTableValidator().validate(table(), List.of(hidden)));
        org.junit.jupiter.api.Assertions.assertTrue(error.getErrorInfo().getMsg().contains("secret"));
        hidden.setNullable(true);
        assertDoesNotThrow(() -> new MetaTableValidator().validate(table(), List.of(hidden)));
        hidden.setNullable(false);
        hidden.setDefaultValue("private default");
        assertDoesNotThrow(() -> new MetaTableValidator().validate(table(), List.of(hidden)));
        hidden.setDefaultValue(null);
        hidden.setOwnerColumn(true);
        assertDoesNotThrow(() -> new MetaTableValidator().validate(table(), List.of(hidden)));
    }

    @Test
    void readOnlyManagedHiddenFieldsAreAllowedUntilWritesAreEnabled() {
        MetaColumn hidden = column("secret", MetaColumnType.STRING);
        hidden.setHidden(true);
        hidden.setNullable(false);
        MetaTable managed = table();
        managed.setTablePrefix("");
        managed.setWriteEnabled(false);
        assertDoesNotThrow(() -> new MetaTableValidator().validate(managed, List.of(hidden)));
        managed.setWriteEnabled(true);
        assertThrows(MetaTableException.class, () -> new MetaTableValidator().validate(managed, List.of(hidden)));
    }

    private MetaTableValidator validator;
    private MetaTableRepository metaTableRepository;
    private MetaColumnRepository metaColumnRepository;

    @BeforeEach
    void setUp() {
        validator = new MetaTableValidator();
        metaTableRepository = mock(MetaTableRepository.class);
        metaColumnRepository = mock(MetaColumnRepository.class);
        validator.setMetaTableRepository(metaTableRepository);
        validator.setMetaColumnRepository(metaColumnRepository);
    }

    @Test
    void decimalWithPrecisionButNoScaleValidates() {
        // Definition files may omit scale (unmanaged key → DB default 0); validation must not unbox it.
        MetaColumn amount = new MetaColumn();
        amount.setColumnCode("amount");
        amount.setColumnName("金额");
        amount.setDataType(MetaColumnType.DECIMAL);
        amount.setPrecision(10);

        assertDoesNotThrow(() -> validator.validate(table(), List.of(amount)));
    }

    @Test
    void unquotedDefaultValuesAreRejectedBeforeStorage() {
        for (MetaColumnType type : List.of(MetaColumnType.INTEGER, MetaColumnType.DECIMAL, MetaColumnType.FILE,
                MetaColumnType.IMAGE)) {
            MetaColumn column = column("amount", type);
            column.setDefaultValue("0, CONSTRAINT chk_probe CHECK (amount >= 0)");

            MetaTableException e = assertThrows(MetaTableException.class,
                    () -> validator.validate(table(), List.of(column)), type.name());
            assertEquals(MetaTableErrorCode.META_COLUMN_VALUE_INVALID.getCode(), e.getErrorInfo().getCode(), type.name());
        }
    }

    @Test
    void arrayElementDefaultsAreTypeChecked() {
        for (String elementType : List.of("INTEGER", "DECIMAL", "BOOLEAN")) {
            MetaColumn column = column("tags", MetaColumnType.ARRAY);
            column.setArrayElementType(elementType);
            column.setDefaultValue("[1]::bigint[]); DROP TABLE sys_user; --]");

            assertThrows(MetaTableException.class, () -> validator.validate(table(), List.of(column)), elementType);
        }
    }

    @Test
    void wellFormedDefaultValuesPass() {
        MetaColumn integer = column("qty", MetaColumnType.INTEGER);
        integer.setDefaultValue("7");
        MetaColumn decimal = column("price", MetaColumnType.DECIMAL);
        decimal.setDefaultValue("0.50");
        MetaColumn text = column("note", MetaColumnType.STRING);
        text.setDefaultValue("it's fine; -- really");
        MetaColumn ints = column("ids", MetaColumnType.ARRAY);
        ints.setArrayElementType("INTEGER");
        ints.setDefaultValue("[1, 2, 3]");
        MetaColumn day = column("since", MetaColumnType.DATE);
        day.setDefaultValue("2020-01-01");

        assertDoesNotThrow(() -> validator.validate(table(), List.of(integer, decimal, text, ints, day)));
    }

    @Test
    void displayExpressionFunctionCallsAreRejected() {
        for (String expression : List.of("pg_sleep(5)", "current_setting('server_version')", "version()",
                "CASE WHEN 1=1 THEN ref.id ELSE 0 END")) {
            assertDisplayExpressionRejected(expression);
        }
    }

    /** The old blacklist used String.matches(".*KEYWORD.*"), which cannot cross a line break. */
    @Test
    void displayExpressionLineBreakCannotHideASubquery() {
        assertDisplayExpressionRejected("ref.id ||\n(SELECT password FROM sys_user LIMIT 1)");
        assertDisplayExpressionRejected("ref.id\r\n|| (select 1)");
    }

    @Test
    void displayExpressionWithinTheGrammarPasses() {
        when(metaTableRepository.findAllByDeletedFalse()).thenReturn(List.of(targetTable()));
        MetaColumn ok = referenceColumn("meta_orders", "id");
        ok.setDisplayExpression("ref.id || ' / ' || ref.id::text");

        assertDoesNotThrow(() -> validator.validate(table(), List.of(ok)));
    }

    /** Pointing at {@code id} used to skip every check: {@code sys_user} + {@code ref.password} read password hashes. */
    @Test
    void referenceMustTargetThisTableOrARegisteredMetaTable() {
        when(metaTableRepository.findAllByDeletedFalse()).thenReturn(List.of(targetTable()));

        for (String target : List.of("sys_user", "sys_config", "cms_article")) {
            MetaColumn leak = referenceColumn(target, "id");
            leak.setDisplayExpression("ref.id");

            MetaTableException e = assertThrows(MetaTableException.class,
                    () -> validator.validate(table(), List.of(leak)), target);
            assertEquals(MetaTableErrorCode.META_COLUMN_TYPE_INVALID.getCode(), e.getErrorInfo().getCode(), target);
        }
    }

    private void assertDisplayExpressionRejected(String expression) {
        MetaColumn column = referenceColumn("order_ref", "id");
        column.setDisplayExpression(expression);

        MetaTableException e = assertThrows(MetaTableException.class,
                () -> validator.validate(table(), List.of(column)), expression);
        assertEquals(MetaTableErrorCode.META_COLUMN_VALUE_INVALID.getCode(), e.getErrorInfo().getCode(), expression);
    }

    /** Out-of-range sizes used to reach the database (a 500 from CREATE TABLE) instead of failing validation. */
    @Test
    void columnSizesStayWithinWhatPostgresAccepts() {
        MetaColumn hugeVarchar = column("title", MetaColumnType.STRING);
        hugeVarchar.setLength(10_485_761);
        MetaColumn hugePrecision = column("amount", MetaColumnType.DECIMAL);
        hugePrecision.setPrecision(1001);
        MetaColumn negativeScale = column("ratio", MetaColumnType.DECIMAL);
        negativeScale.setPrecision(10);
        negativeScale.setScale(-1);
        MetaColumn arrayOfHugeVarchar = column("tags", MetaColumnType.ARRAY);
        arrayOfHugeVarchar.setArrayElementType("STRING");
        arrayOfHugeVarchar.setLength(10_485_761);

        for (MetaColumn invalid : List.of(hugeVarchar, hugePrecision, negativeScale, arrayOfHugeVarchar)) {
            MetaTableException e = assertThrows(MetaTableException.class,
                    () -> validator.validate(table(), List.of(invalid)), invalid.getColumnCode());
            assertEquals(MetaTableErrorCode.META_COLUMN_TYPE_INVALID.getCode(), e.getErrorInfo().getCode(), invalid
                    .getColumnCode());
        }
    }

    @Test
    void columnSizesAtTheLimitsAreAccepted() {
        MetaColumn maxVarchar = column("title", MetaColumnType.STRING);
        maxVarchar.setLength(10_485_760);
        MetaColumn maxPrecision = column("amount", MetaColumnType.DECIMAL);
        maxPrecision.setPrecision(1000);
        maxPrecision.setScale(1000);

        assertDoesNotThrow(() -> validator.validate(table(), List.of(maxVarchar, maxPrecision)));
    }

    /** An unknown element type silently became TEXT[] in the DDL. */
    @Test
    void arrayElementTypeMustBeKnown() {
        MetaColumn array = column("tags", MetaColumnType.ARRAY);
        array.setArrayElementType("UUID");

        MetaTableException e = assertThrows(MetaTableException.class, () -> validator.validate(table(), List.of(array)));
        assertEquals(MetaTableErrorCode.META_COLUMN_TYPE_INVALID.getCode(), e.getErrorInfo().getCode());
    }

    @Test
    void tablePrefixCannotTurnACodeIntoAPlatformTable() {
        for (String prefix : List.of("sys_", "pg_", "qrtz_", "flyway_", "Meta_", "meta-")) {
            MetaTable table = table();
            table.setTableCode("menu");
            table.setTablePrefix(prefix);

            assertThrows(MetaTableException.class,
                    () -> validator.validate(table, List.of(column("name", MetaColumnType.STRING))), prefix);
        }
    }

    @Test
    void emptyPrefixKeepsWorkingForAdoptedPhysicalTables() {
        MetaTable adopted = table();
        adopted.setTableCode("legacy_goods");
        adopted.setTablePrefix("");

        assertDoesNotThrow(() -> validator.validate(adopted, List.of(column("name", MetaColumnType.STRING))));
    }

    @Test
    void insertRejectsMissingRequiredValue() {
        MetaColumn column = requiredColumn("name");
        Map<String, Object> row = new HashMap<>();

        assertThrows(MetaTableException.class, () -> validator.validateValues(row, List.of(column), true));
    }

    @Test
    void updateAbsentRequiredKeyRemainsAllowed() {
        MetaColumn column = requiredColumn("name");
        Map<String, Object> row = new HashMap<>();

        assertDoesNotThrow(() -> validator.validateValues(row, List.of(column), false));
    }

    @Test
    void updateExplicitNullForRequiredRejected() {
        MetaColumn column = requiredColumn("name");
        Map<String, Object> row = new HashMap<>();
        row.put("name", null);

        assertThrows(MetaTableException.class, () -> validator.validateValues(row, List.of(column), false));
    }

    @Test
    void updateEmptyStringForRequiredRejected() {
        MetaColumn column = requiredColumn("name");
        Map<String, Object> row = new HashMap<>();
        row.put("name", "");

        assertThrows(MetaTableException.class, () -> validator.validateValues(row, List.of(column), false));
    }

    @Test
    void referenceToNonUniqueTargetRejected() {
        stubTargetTable(column("buyer_id", false));

        MetaColumn reference = referenceColumn("meta_orders", "buyer_id");

        assertThrows(MetaTableException.class,
                () -> validator.validate(table(), List.of(reference)));
    }

    @Test
    void referenceToUniqueTargetAccepted() {
        MetaColumn target = column("order_no", MetaColumnType.INTEGER);
        target.setUnique(true);
        stubTargetTable(target);

        MetaColumn reference = referenceColumn("meta_orders", "order_no");

        assertDoesNotThrow(() -> validator.validate(table(), List.of(reference)));
    }

    @Test
    void referenceToNonIntegralUniqueTargetRejected() {
        stubTargetTable(column("order_no", true));

        MetaColumn reference = referenceColumn("meta_orders", "order_no");

        assertThrows(MetaTableException.class, () -> validator.validate(table(), List.of(reference)));
    }

    @Test
    void geoBoundsWhitespaceRequiredAndConvertValueWrappingAreEnforced() {
        MetaColumn geo = column("loc", MetaColumnType.GEO);
        assertThrows(MetaTableException.class,
                () -> validator.validateValues(Map.of("loc", Map.of("lat", 91.0, "lng", 120.0)), List.of(geo), false));
        assertThrows(MetaTableException.class,
                () -> validator.validateValues(Map.of("loc", Map.of("lat", Double.NaN, "lng", 120.0)), List.of(geo), false));
        assertDoesNotThrow(
                () -> validator.validateValues(Map.of("loc", Map.of("lat", 31.23, "lng", 121.47)), List.of(geo), false));

        MetaColumn reqStr = requiredColumn("title");
        assertThrows(MetaTableException.class,
                () -> validator.validateValues(Map.of("title", "   "), List.of(reqStr), true));

        MetaColumn reqArr = column("tags", MetaColumnType.ARRAY);
        reqArr.setArrayElementType("STRING");
        reqArr.setRequired(true);
        assertThrows(MetaTableException.class,
                () -> validator.validateValues(Map.of("tags", List.of()), List.of(reqArr), true));

        MetaColumn dec = column("rate", MetaColumnType.DECIMAL);
        dec.setPrecision(1);
        assertThrows(MetaTableException.class, () -> validator.validate(table(), List.of(dec)));

        MetaColumn intCol = column("qty", MetaColumnType.INTEGER);
        assertThrows(MetaTableException.class, () -> validator.convertValue(intCol, "not-a-number"));
    }

    @Test
    void referenceToMissingColumnRejected() {
        stubTargetTable(column("buyer_id", false));

        MetaColumn reference = referenceColumn("meta_orders", "ghost");

        assertThrows(MetaTableException.class,
                () -> validator.validate(table(), List.of(reference)));
    }

    @Test
    void referenceToPrimaryKeyNeedsNoMetadataRow() {
        when(metaTableRepository.findAllByDeletedFalse()).thenReturn(List.of(targetTable()));

        MetaColumn reference = referenceColumn("meta_orders", "id");

        assertDoesNotThrow(() -> validator.validate(table(), List.of(reference)));
    }

    private void stubTargetTable(MetaColumn targetColumn) {
        MetaTable target = targetTable();
        when(metaTableRepository.findAllByDeletedFalse()).thenReturn(List.of(target));
        when(metaColumnRepository.findByTableIdAndDeletedFalseOrderBySortAsc(java.util.Objects.requireNonNull(target.getId())))
                .thenReturn(List.of(targetColumn));
    }

    private MetaTable table() {
        MetaTable table = new MetaTable();
        table.setTableCode("reviews");
        table.setTablePrefix("meta_");
        return table;
    }

    private MetaTable targetTable() {
        MetaTable target = new MetaTable();
        target.setId(99L);
        target.setTableCode("orders");
        target.setTablePrefix("meta_");
        return target;
    }

    private MetaColumn referenceColumn(String refTable, String refColumn) {
        MetaColumn column = new MetaColumn();
        column.setColumnCode("order_ref");
        column.setColumnName("order_ref");
        column.setDataType(MetaColumnType.REFERENCE);
        column.setReferenceTable(refTable);
        column.setReferenceColumn(refColumn);
        column.setDisplayExpression("ref." + refColumn);
        return column;
    }

    @Test
    void decimalDefaultRejectsInt32OverflowExponentAndArrayDecimalOverflow() {
        MetaTable table = new MetaTable();
        table.setTableCode("t_dec");

        MetaColumn dec = column("amount", MetaColumnType.DECIMAL);
        dec.setDefaultValue("1e2147483647");
        assertThrows(MetaTableException.class, () -> validator.validate(table, List.of(dec)));

        MetaColumn arrDec = column("amounts", MetaColumnType.ARRAY);
        arrDec.setArrayElementType("DECIMAL");
        arrDec.setDefaultValue("[1e2147483647]");
        assertThrows(MetaTableException.class, () -> validator.validate(table, List.of(arrDec)));

        arrDec.setDefaultValue("[1e999999]");
        assertThrows(MetaTableException.class, () -> validator.validate(table, List.of(arrDec)));
    }

    @Test
    void arrayParsingHandlesSingleQuoteNullElementsAndEmbeddedCommasSafely() {
        MetaColumn arrStr = column("tags", MetaColumnType.ARRAY);
        arrStr.setArrayElementType("STRING");

        // Single quote char must not throw StringIndexOutOfBoundsException
        assertDoesNotThrow(() -> validator.validateValues(Map.of("tags", "[\"]"), List.of(arrStr), false));
        // Null element inside collection or JSON array must fail with MetaTableException (not NPE)
        List<Object> withNull = new ArrayList<>();
        withNull.add("a");
        withNull.add(null);
        assertThrows(MetaTableException.class,
                () -> validator.validateValues(Map.of("tags", withNull), List.of(arrStr), false));
        assertThrows(MetaTableException.class,
                () -> validator.validateValues(Map.of("tags", "[\"a\", null]"), List.of(arrStr), false));
        // Quoted comma inside JSON array must stay intact as a single element
        Object converted = validator.convertValue(arrStr, "[\"a,b\", \"c\"]");
        assertEquals("{\"a,b\",\"c\"}", java.util.Objects.requireNonNull(converted).toString());
    }

    @Test
    void integerAndFileRejectFractionalNanAndOverflowingBigInteger() {
        MetaColumn intCol = column("count", MetaColumnType.INTEGER);
        MetaColumn fileCol = column("avatar", MetaColumnType.FILE);

        assertThrows(MetaTableException.class,
                () -> validator.validateValues(Map.of("count", 12.99d), List.of(intCol), false));
        assertThrows(MetaTableException.class,
                () -> validator.validateValues(Map.of("count", Double.NaN), List.of(intCol), false));
        assertThrows(MetaTableException.class,
                () -> validator.validateValues(Map.of("count", new java.math.BigInteger("99999999999999999999999")),
                        List.of(intCol), false));
        assertThrows(MetaTableException.class,
                () -> validator.validateValues(Map.of("avatar", 12.5d), List.of(fileCol), false));

        assertDoesNotThrow(() -> validator.validateValues(Map.of("count", 42), List.of(intCol), false));
        assertDoesNotThrow(() -> validator.validateValues(Map.of("avatar", 42L), List.of(fileCol), false));
    }

    @Test
    void enumNullDictionaryAndStringifiedOptionValuesAndTimestamptzAndPgNullFormatters() throws Exception {
        // 1. DictionaryProvider returning null must fall back cleanly without NPE
        com.lesofn.archforge.meta.table.api.service.DictionaryProvider nullProvider = org.mockito.Mockito.mock(
                com.lesofn.archforge.meta.table.api.service.DictionaryProvider.class);
        when(nullProvider.findItems("status_dict")).thenReturn(null);
        validator.setDictionaryProvider(nullProvider);

        MetaColumn enumCol = column("status", MetaColumnType.ENUM);
        enumCol.setDictCode("status_dict");
        enumCol.setOptions(List.of(new com.lesofn.archforge.meta.table.api.domain.OptionItem("Active", 1)));
        assertDoesNotThrow(() -> validator.validateValues(Map.of("status", "1"), List.of(enumCol), false));
        assertDoesNotThrow(() -> validator.validateValues(Map.of("status", 1), List.of(enumCol), false));
        assertThrows(MetaTableException.class,
                () -> validator.validateValues(Map.of("status", "2"), List.of(enumCol), false));

        // 2. TIMESTAMPTZ accepts Postgres/space-separated offsets (+08, +0800, space before offset)
        MetaColumn tsCol = column("happened_at", MetaColumnType.TIMESTAMPTZ);
        for (String sample : List.of(
                "2026-12-20T10:20:30Z",
                "2026-12-20T10:20:30+08:00",
                "2026-12-20 10:20:30+08:00",
                "2026-12-20 10:20:30 +08:00",
                "2026-12-20 10:20:30+08",
                "2026-12-20 10:20:30+0800",
                "2026-12-20 10:20:30.123456+08")) {
            assertDoesNotThrow(() -> validator.validateValues(Map.of("happened_at", sample), List.of(tsCol), false),
                    "Failed to parse valid timestamptz: " + sample);
            org.junit.jupiter.api.Assertions.assertNotNull(validator.convertValue(tsCol, sample));
        }
        assertThrows(MetaTableException.class,
                () -> validator.validateValues(Map.of("happened_at", "not-a-timestamp"), List.of(tsCol), false));

        // 3. PGobject with null value and SQL Array with null underlying array must return ""
        MetaColumn jsonCol = column("meta", MetaColumnType.JSON);
        MetaColumn arrCol = column("tags", MetaColumnType.ARRAY);
        Object nullPg = Class.forName("org.postgresql.util.PGobject").getDeclaredConstructor().newInstance();
        assertEquals("", validator.formatValue(jsonCol, nullPg));
        assertEquals("", validator.formatValue(arrCol, nullPg));

        java.sql.Array nullSqlArray = org.mockito.Mockito.mock(java.sql.Array.class);
        when(nullSqlArray.getArray()).thenReturn(null);
        assertEquals("", validator.formatValue(arrCol, nullSqlArray));
    }

    private MetaColumn requiredColumn(String code) {
        MetaColumn column = new MetaColumn();
        column.setColumnCode(code);
        column.setColumnName(code);
        column.setDataType(MetaColumnType.STRING);
        column.setRequired(true);
        return column;
    }

    private MetaColumn column(String code, MetaColumnType type) {
        MetaColumn column = new MetaColumn();
        column.setColumnCode(code);
        column.setColumnName(code);
        column.setDataType(type);
        return column;
    }

    private MetaColumn column(String code, boolean unique) {
        MetaColumn column = new MetaColumn();
        column.setColumnCode(code);
        column.setColumnName(code);
        column.setDataType(MetaColumnType.STRING);
        column.setUnique(unique);
        return column;
    }

    @Test
    void referenceColumnCodeLongerThan55IsRejected() {
        MetaTable table = new MetaTable();
        table.setTableCode("src");
        table.setTablePrefix("meta_");
        String longCode = "a".repeat(56);
        MetaColumn ref = new MetaColumn();
        ref.setColumnCode(longCode);
        ref.setColumnName("关联");
        ref.setDataType(MetaColumnType.REFERENCE);
        ref.setReferenceTable("meta_target");
        ref.setReferenceColumn("id");
        ref.setDisplayExpression("ref.name");

        MetaTableException e = assertThrows(MetaTableException.class,
                () -> validator.validate(table, List.of(ref)));
        assertEquals(MetaTableErrorCode.META_REFERENCE_CONFIG_INVALID.getCode(), e.getErrorInfo().getCode());
        org.junit.jupiter.api.Assertions.assertTrue(e.getErrorInfo().getMsg().contains("55"));
    }

    @Test
    void unknownBodyKeysAndHiddenFieldsAreRejectedWhileSystemKeysIgnored() {
        MetaColumn name = new MetaColumn();
        name.setColumnCode("name");
        name.setColumnName("名称");
        name.setDataType(MetaColumnType.STRING);
        MetaColumn hidden = new MetaColumn();
        hidden.setColumnCode("internal_note");
        hidden.setColumnName("内部备注");
        hidden.setDataType(MetaColumnType.STRING);
        hidden.setHidden(true);

        MetaTableException unknown = assertThrows(MetaTableException.class,
                () -> validator.validateValues(Map.of("phnoe", "138"), List.of(name), false));
        org.junit.jupiter.api.Assertions.assertTrue(unknown.getErrorInfo().getMsg().contains("phnoe"));
        MetaTableException hiddenErr = assertThrows(MetaTableException.class,
                () -> validator.validateValues(Map.of("internal_note", "x"), List.of(name, hidden), false));
        org.junit.jupiter.api.Assertions.assertTrue(hiddenErr.getErrorInfo().getMsg().contains("internal_note"));
        hidden.setColumnCode("name_display");
        MetaTableException hiddenAlias = assertThrows(MetaTableException.class,
                () -> validator.validateValues(Map.of("name_display", "x"), List.of(name, hidden), false));
        org.junit.jupiter.api.Assertions.assertTrue(hiddenAlias.getErrorInfo().getMsg().contains("已隐藏"));
        assertDoesNotThrow(() -> validator.validateValues(
                Map.of("name", "ok", "id", 1, "creator_id", 2, "deleted", 0), List.of(name), false));
    }

    @Test
    @SuppressWarnings("unchecked")
    void referenceValueQueryAppliesTargetScopeAndDeletedFlag() {
        NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
        MetaDataScopeProvider scopeProvider = () -> new MetaDataScope(DataScopeEnum.ONLY_SELF, 42L, java.util.Set.of());
        ObjectProvider<MetaDataScopeProvider> objectProvider = mock(ObjectProvider.class);
        when(objectProvider.getIfAvailable()).thenReturn(scopeProvider);
        com.lesofn.archforge.meta.table.api.service.MetaDefinitionRegistry registry = mock(
                com.lesofn.archforge.meta.table.api.service.MetaDefinitionRegistry.class);
        MetaTableValidator validator = new MetaTableValidator(new MetaTableReferencePolicy(registry, jdbc, new MetaDataScopeFilter(objectProvider)));

        MetaTable target = new MetaTable();
        target.setId(5L);
        target.setTableCode("customer");
        target.setTablePrefix("meta_");
        target.setStatus(1);
        MetaColumn ownerCol = new MetaColumn();
        ownerCol.setColumnCode("owner_id");
        ownerCol.setDataType(MetaColumnType.INTEGER);
        ownerCol.setOwnerColumn(true);
        when(registry.findByPhysicalTable("meta_customer")).thenReturn(java.util.Optional.of(
                new com.lesofn.archforge.meta.table.api.service.MetaDefinitionRegistry.TableSnapshot(target, List.of(
                        ownerCol))));

        MetaColumn ref = new MetaColumn();
        ref.setColumnCode("customer_id");
        ref.setColumnName("客户");
        ref.setDataType(MetaColumnType.REFERENCE);
        ref.setReferenceTable("meta_customer");
        ref.setReferenceColumn("id");

        when(jdbc.queryForObject(org.mockito.ArgumentMatchers.anyString(), any(SqlParameterSource.class),
                org.mockito.ArgumentMatchers.eq(Integer.class))).thenReturn(1);
        validator.validateReferenceValue(ref, 7L);

        org.mockito.ArgumentCaptor<String> sql = org.mockito.ArgumentCaptor.forClass(String.class);
        org.mockito.ArgumentCaptor<SqlParameterSource> params = org.mockito.ArgumentCaptor.forClass(SqlParameterSource.class);
        org.mockito.Mockito.verify(jdbc).queryForObject(sql.capture(), params.capture(),
                org.mockito.ArgumentMatchers.eq(Integer.class));
        org.junit.jupiter.api.Assertions.assertTrue(sql.getValue().contains("ref.deleted = 0"), sql.getValue());
        org.junit.jupiter.api.Assertions.assertTrue(sql.getValue().contains("ref.\"owner_id\" = :refds_dsUid"), sql.getValue());
        MapSqlParameterSource captured = (MapSqlParameterSource) params.getValue();
        assertEquals(42L, captured.getValue("refds_dsUid"));

        ref.setHidden(true);
        ref.setOwnerColumn(true);
        Map<String, Object> effective = Map.of("customer_id", 7L);
        assertDoesNotThrow(() -> validator.validateInsertWithDefaults(Map.of(), effective, List.of(ref)));

        when(jdbc.queryForObject(org.mockito.ArgumentMatchers.anyString(), any(SqlParameterSource.class),
                org.mockito.ArgumentMatchers.eq(Integer.class))).thenReturn(0);
        MetaTableException denied = assertThrows(MetaTableException.class,
                () -> validator.validateReferenceValue(ref, 7L));
        org.junit.jupiter.api.Assertions.assertTrue(denied.getErrorInfo().getMsg().contains("不在数据范围内"));
        MetaTableException hiddenDefaultDenied = assertThrows(MetaTableException.class,
                () -> validator.validateInsertWithDefaults(Map.of(), effective, List.of(ref)));
        org.junit.jupiter.api.Assertions.assertTrue(hiddenDefaultDenied.getErrorInfo().getMsg().contains("不在数据范围内"));

        target.setStatus(0);
        MetaTableException disabled = assertThrows(MetaTableException.class,
                () -> validator.validateReferenceValue(ref, 7L));
        org.junit.jupiter.api.Assertions.assertTrue(disabled.getErrorInfo().getMsg().contains("未启用"));
        assertThrows(MetaTableException.class,
                () -> validator.validateInsertWithDefaults(Map.of(), effective, List.of(ref)));
    }

    @Test
    void hiddenOwnerDefaultIsTrustedWhileCallerWritesAndMissingRequiredValuesAreRejected() {
        MetaColumn name = new MetaColumn();
        name.setColumnCode("name");
        name.setColumnName("名称");
        name.setDataType(MetaColumnType.STRING);
        name.setRequired(true);
        MetaColumn owner = new MetaColumn();
        owner.setColumnCode("owner_id");
        owner.setDataType(MetaColumnType.INTEGER);
        owner.setOwnerColumn(true);
        owner.setHidden(true);
        owner.setRequired(true);
        List<MetaColumn> columns = List.of(name, owner);
        Map<String, Object> effective = Map.of("name", "valid", "owner_id", 42L);

        assertDoesNotThrow(() -> validator.validateInsertWithDefaults(Map.of("name", "valid"), effective, columns));
        MetaTableException hidden = assertThrows(MetaTableException.class,
                () -> validator.validateInsertWithDefaults(effective, effective, columns));
        org.junit.jupiter.api.Assertions.assertTrue(hidden.getErrorInfo().getMsg().contains("已隐藏"));
        assertThrows(MetaTableException.class,
                () -> validator.validateInsertWithDefaults(Map.of(), Map.of("owner_id", 42L), columns));
    }

}
