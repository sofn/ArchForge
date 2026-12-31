package com.lesofn.archforge.server.admin.metatable;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lesofn.archforge.common.persistence.testsupport.AbstractIntegrationTest;
import com.lesofn.archforge.meta.table.api.domain.MetaColumn;
import com.lesofn.archforge.meta.table.api.domain.MetaColumnType;
import com.lesofn.archforge.meta.table.api.domain.MetaTable;
import com.lesofn.archforge.meta.table.api.service.MetaTableAdminService;
import com.lesofn.archforge.meta.table.api.service.MetaTableImportService;
import com.lesofn.archforge.server.admin.Application;
import com.lesofn.archforge.user.api.domain.SysUser;
import com.lesofn.archforge.user.api.service.SysUserService;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Real HTTP + PostgreSQL regression matrix from the 2026-12-31 meta-table review: role-vs-endpoint
 * permissions, unregister-only managed delete, id-less schema update safety, force confirmation on
 * destructive DDL, cross-table reference scope, atomic import, hidden/disabled/unknown keys, search
 * wildcard escaping, export filters and round-trip.
 */
@SpringBootTest(classes = Application.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "arch-forge.designer.enabled=true")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class MetaTableReviewGuardIntegrationTest extends AbstractIntegrationTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String PASSWORD = "MetaGuard-Passw0rd1!";

    @LocalServerPort
    private int port;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private SysUserService users;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private MetaTableAdminService adminService;
    @Autowired
    private MetaTableImportService importService;

    @Test
    void designerEndpointsRequireDesignPermissionNotRowOrLegacyGlobalPermissions() {
        MetaTable table = createTable("rvdes", List.of(stringCol("name", 64)));
        String code = table.getTableCode();
        String rowToken = loginUser("rv_row_only", 1, List.of(code + ":list", code + ":add", code + ":edit", code + ":remove",
                "meta-table:list", "meta-table:add", "meta-table:edit", "meta-table:remove"));

        assertEquals(403, post("/admin/meta-table/designer/list", rowToken, Map.of()).status());
        assertEquals(403, get("/admin/meta-table/" + code + "/definition", rowToken).status());
        assertEquals(403, get("/admin/meta-table/importable-tables", rowToken).status());
        assertEquals(403, get("/admin/meta-table/import-preview?tableName=sys_user", rowToken).status());
        assertEquals(403, get("/admin/meta-table/" + code + "/migrations", rowToken).status());
        assertEquals(403, get("/admin/meta-table/" + code + "/delete-check", rowToken).status());
        assertEquals(403, post("/admin/meta-table/" + code + "/schema-preview", rowToken,
                Map.of("tableName", code, "columns", List.of(columnPayload("name", "Name", "STRING")))).status());
        assertEquals(403, post("/admin/meta-table/create", rowToken, Map.of()).status());
        assertEquals(403, put("/admin/meta-table/" + code, rowToken, Map.of("tableName", code)).status());
        assertEquals(403, patch("/admin/meta-table/" + code, rowToken, Map.of("tableName", code)).status());
        assertEquals(403, delete("/admin/meta-table/" + code + "?force=true", rowToken).status());

        String designToken = loginUser("rv_design", 1, List.of("meta-table:design"));
        assertSuccess(post("/admin/meta-table/designer/list", designToken, Map.of("keyword", code, "pageSize", 10)));
        assertSuccess(get("/admin/meta-table/" + code + "/definition", designToken));
        assertSuccess(get("/admin/meta-table/importable-tables", designToken));
        assertSuccess(post("/admin/meta-table/" + code + "/schema-preview", designToken,
                Map.of("tableName", code, "columns", List.of(columnPayload("name", "Name", "STRING")))));
        assertEquals(403, post("/admin/meta-table/import", rowToken, Map.of()).status());
        assertEquals(403, post("/admin/meta-table/" + code + "/copy", rowToken, Map.of()).status());
        assertEquals(403, post("/admin/meta-table/" + code + "/generate", rowToken, Map.of()).status());
        assertEquals(403, get("/admin/meta-table/" + code + "/export-migration", rowToken).status());
    }

    @Test
    void deletingManagedTableOnlyUnregistersAndNeverDropsPhysicalTable() {
        execPhysicalTable("rv_managed_biz");
        jdbc.update("INSERT INTO rv_managed_biz(label, deleted) VALUES ('keep-me', 0)");
        Long id = importService.importTable("rv_managed_biz", "业务表", null, 1L);
        String designToken = loginUser("rv_unreg_design", 1, List.of("meta-table:design"));

        Answer answer = delete("/admin/meta-table/rv_managed_biz?force=true", designToken);

        assertSuccess(answer);
        assertEquals(Integer.valueOf(1), jdbc.queryForObject("SELECT COUNT(*) FROM rv_managed_biz WHERE label = 'keep-me'",
                Integer.class));
        assertEquals(Integer.valueOf(1), jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_meta_table WHERE id = ? AND deleted = 1", Integer.class, id));
        assertEquals(Integer.valueOf(1), jdbc.queryForObject(
                "SELECT COUNT(*) FROM pg_tables WHERE schemaname = current_schema() AND tablename = 'rv_managed_biz'",
                Integer.class));
    }

    @Test
    void idLessUpdateMatchesByCodeAndDangerousChangeNeedsForce() {
        MetaTable table = createTable("rv_schema", List.of(stringCol("a", 64), stringCol("b", 64)));
        String code = table.getTableCode();
        String token = loginUser("rv_schema_user", 1, List.of("meta-table:design", code + ":list", code + ":add"));
        Long created = assertCreated(post("/admin/meta-table/" + code + "/data/create", token, Map.of("a", "v1", "b", "v2")));

        Map<String, Object> noIds = new LinkedHashMap<>();
        noIds.put("columnCode", "a");
        noIds.put("columnName", "A renamed label");
        noIds.put("dataType", "STRING");
        noIds.put("length", 64);
        noIds.put("nullable", true);
        Map<String, Object> keepB = columnPayload("b", "B", "STRING");

        Answer sameCols = put("/admin/meta-table/" + code, token,
                Map.of("tableName", code, "columns", List.of(noIds, keepB)));
        assertSuccess(sameCols);
        JsonNode rows = JSON.readTree(post("/admin/meta-table/" + code + "/data", token, Map.of("pageSize", 10)).body())
                .path("data").path("list");
        assertEquals(1, rows.size(), rows.toString());
        assertEquals("v1", rows.get(0).path("a").asString());
        assertEquals("v2", rows.get(0).path("b").asString());

        Answer dropWithoutForce = put("/admin/meta-table/" + code, token,
                Map.of("tableName", code, "columns", List.of(columnPayload("a", "A", "STRING"))));
        assertBusinessError(dropWithoutForce);
        assertTrue(messageOf(dropWithoutForce).contains("force=true"), dropWithoutForce.body());
        assertEquals(Integer.valueOf(2), jdbc.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_name = ? AND column_name IN ('a', 'b')",
                Integer.class, "meta_" + code));
        assertEquals("v2", jdbc.queryForObject("SELECT b FROM \"meta_" + code + "\" WHERE id = ?", String.class, created));

        Answer dropWithForce = put("/admin/meta-table/" + code, token,
                Map.of("tableName", code, "force", true, "columns", List.of(columnPayload("a", "A", "STRING"))));
        assertSuccess(dropWithForce);
        assertEquals(Integer.valueOf(1), jdbc.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_name = ? AND column_name IN ('a', 'b')",
                Integer.class, "meta_" + code));
    }

    @Test
    void referenceDisplayAndWriteEnforceTargetDataScopeAndSoftDelete() throws Exception {
        MetaTable cust = new MetaTable();
        cust.setTableCode("rv_cust");
        cust.setTableName("客户");
        cust.setTablePrefix("meta_");
        cust.setStatus(1);
        MetaColumn custName = stringCol("name", 64);
        MetaColumn custOwner = new MetaColumn();
        custOwner.setColumnCode("owner_id");
        custOwner.setColumnName("负责人");
        custOwner.setDataType(MetaColumnType.INTEGER);
        custOwner.setOwnerColumn(true);
        custOwner.setNullable(true);
        adminService.create(cust, List.of(custName, custOwner));

        MetaColumn refCol = new MetaColumn();
        refCol.setColumnCode("cust_id");
        refCol.setColumnName("客户引用");
        refCol.setDataType(MetaColumnType.REFERENCE);
        refCol.setReferenceTable("meta_rv_cust");
        refCol.setReferenceColumn("id");
        refCol.setDisplayExpression("ref.name");
        refCol.setNullable(true);
        createTable("rv_ord", List.of(refCol));

        String token = loginUser("rv_ref_self", 5, List.of("rv_ord:list", "rv_ord:add", "rv_ord:import", "rv_ord:export",
                "rv_cust:list"));
        Long viewerUid = jdbc.queryForObject("SELECT user_id FROM sys_user WHERE username = 'rv_ref_self'", Long.class);
        long ownCust = Objects.requireNonNull(jdbc.queryForObject(
                "INSERT INTO meta_rv_cust(name, owner_id, deleted) VALUES ('甲公司', ?, 0) RETURNING id", Long.class, viewerUid));
        long otherCust = Objects.requireNonNull(jdbc.queryForObject(
                "INSERT INTO meta_rv_cust(name, owner_id, deleted) VALUES ('乙公司', 999999, 0) RETURNING id", Long.class));
        jdbc.update("INSERT INTO \"meta_rv_ord\"(cust_id, deleted, creator_id) VALUES (?, 0, ?)", otherCust, viewerUid);

        Answer selfOrder = post("/admin/meta-table/rv_ord/data/create", token, Map.of("cust_id", ownCust));
        assertSuccess(selfOrder);
        Answer foreignOrder = post("/admin/meta-table/rv_ord/data/create", token, Map.of("cust_id", otherCust));
        assertBusinessError(foreignOrder);

        JsonNode orders = JSON.readTree(post("/admin/meta-table/rv_ord/data", token, Map.of("pageSize", 20)).body())
                .path("data").path("list");
        int displayFound = 0;
        for (JsonNode row : orders) {
            long cid = row.path("cust_id").asLong();
            if (cid == ownCust) {
                assertEquals("甲公司", row.path("cust_id_display").asString(), row.toString());
                displayFound++;
            } else if (cid == otherCust) {
                assertTrue(row.path("cust_id_display").isNull() || row.path("cust_id_display").isMissingNode(),
                        "out-of-scope target display must not leak: " + row);
            }
        }
        assertEquals(1, displayFound, orders.toString());
        assertExcelReferenceDisplays(token, true);

        jdbc.update("UPDATE sys_meta_table_column SET is_hidden = 1 WHERE table_id = ? AND column_code = 'name'", cust.getId());
        assertReferenceDisplaysMasked(post("/admin/meta-table/rv_ord/data", token, Map.of("pageSize", 20)), 2);
        assertExcelReferenceDisplays(token, false);
        jdbc.update("UPDATE sys_meta_table_column SET is_hidden = 0 WHERE table_id = ? AND column_code = 'name'", cust.getId());
        jdbc.update("UPDATE sys_meta_table SET status = 0 WHERE id = ?", cust.getId());
        assertReferenceDisplaysMasked(post("/admin/meta-table/rv_ord/data", token, Map.of("pageSize", 20)), 2);
        assertExcelReferenceDisplays(token, false);
        assertBusinessError(post("/admin/meta-table/rv_ord/data/create", token, Map.of("cust_id", ownCust)));
        jdbc.update("UPDATE sys_meta_table SET status = 1, deleted = 1 WHERE id = ?", cust.getId());
        assertReferenceDisplaysMasked(post("/admin/meta-table/rv_ord/data", token, Map.of("pageSize", 20)), 2);
        assertExcelReferenceDisplays(token, false);
        assertBusinessError(post("/admin/meta-table/rv_ord/data/create", token, Map.of("cust_id", ownCust)));
        jdbc.update("UPDATE sys_meta_table SET deleted = 0 WHERE id = ?", cust.getId());

        jdbc.update("UPDATE meta_rv_cust SET deleted = 1 WHERE id = ?", ownCust);
        assertExcelReferenceDisplays(token, false);
        JsonNode afterDelete = JSON.readTree(post("/admin/meta-table/rv_ord/data", token, Map.of("pageSize", 20)).body())
                .path("data").path("list");
        for (JsonNode row : afterDelete) {
            if (row.path("cust_id").asLong() == ownCust) {
                assertTrue(row.path("cust_id_display").isNull() || row.path("cust_id_display").isMissingNode(),
                        "soft-deleted target display must not leak: " + row);
            }
        }
        Answer importDeletedRef = importCsv("rv_ord", token, "cust_id\n" + ownCust + "\n");
        assertSuccess(importDeletedRef);
        assertTrue(JSON.readTree(importDeletedRef.body()).path("data").path("failed").asInt() >= 1,
                importDeletedRef.body());
    }

    @Test
    void failedImportRollsBackAllBatchesAndRejectsManagedWriteWithoutOptIn() throws Exception {
        MetaColumn codeCol = stringCol("code", 64);
        codeCol.setUnique(true);
        createTable("rv_imp", List.of(codeCol));
        String impToken = loginUser("rv_imp_user", 1, List.of("rv_imp:import", "rv_imp:list"));

        StringBuilder csv = new StringBuilder("code\n");
        for (int i = 0; i < 1200; i++) {
            csv.append(i == 1199 ? "dup-key" : (i == 0 ? "dup-key" : "row-" + i)).append('\n');
        }
        Answer failedImport = importCsv("rv_imp", impToken, csv.toString());
        assertBusinessError(failedImport);
        assertEquals(Integer.valueOf(0), jdbc.queryForObject("SELECT COUNT(*) FROM meta_rv_imp", Integer.class),
                "all earlier batches must roll back on batch failure");

        execPhysicalTable("rv_managed_ro");
        Long managedId = importService.importTable("rv_managed_ro", "只读纳管", null, 1L);
        String designToken = loginUser("rv_ro_design", 1, List.of("meta-table:design"));
        String userToken = loginUser("rv_ro_user", 1, List.of("rv_managed_ro:add", "rv_managed_ro:edit",
                "rv_managed_ro:remove", "rv_managed_ro:import"));

        assertBusinessError(post("/admin/meta-table/rv_managed_ro/data/create", userToken, Map.of("label", "x")));
        jdbc.update("INSERT INTO rv_managed_ro(label, deleted) VALUES ('keep', 0)");
        Long existing = jdbc.queryForObject("SELECT id FROM rv_managed_ro WHERE label = 'keep'", Long.class);
        assertBusinessError(put("/admin/meta-table/rv_managed_ro/data/" + existing, userToken, Map.of("label", "changed")));
        assertBusinessError(post("/admin/meta-table/rv_managed_ro/data/" + existing + "/delete", userToken, Map.of()));
        assertBusinessError(importCsv("rv_managed_ro", userToken, "label\nimported\n"));
        assertEquals(Integer.valueOf(1), jdbc.queryForObject(
                "SELECT COUNT(*) FROM rv_managed_ro WHERE label = 'keep' AND deleted = 0",
                Integer.class));
        Answer patch = patch("/admin/meta-table/rv_managed_ro", designToken, Map.of("tableName", "只读纳管",
                "writeEnabled", true));
        assertSuccess(patch);
        assertNotNull(managedId);
        assertSuccess(post("/admin/meta-table/rv_managed_ro/data/create", userToken, Map.of("label", "x")));
    }

    @Test
    void hiddenDisabledUnknownKeysSearchWildcardAndExportRoundTrip() throws Exception {
        MetaColumn name = stringCol("name", 64);
        name.setSearchable(true);
        MetaColumn note = stringCol("note", 64);
        note.setHidden(true);
        MetaColumn price = new MetaColumn();
        price.setColumnCode("price");
        price.setColumnName("余额");
        price.setDataType(MetaColumnType.DECIMAL);
        price.setPrecision(10);
        price.setScale(2);
        price.setNullable(true);
        price.setSearchable(false);
        MetaTable table = createTable("rv_data", List.of(name, note, price));
        String code = table.getTableCode();
        assertEquals(Integer.valueOf(1), jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_meta_table_column WHERE table_id = ? AND column_code = 'name' AND search_type IS NULL",
                Integer.class, table.getId()), "V33 dropped search_type default");

        String token = loginUser("rv_data_user", 1, List.of(code + ":list", code + ":add", code + ":edit",
                code + ":export", code + ":import"));

        Answer withSystem = post("/admin/meta-table/" + code + "/data/create", token,
                Map.of("name", "alpha", "price", "-12.50", "id", 999999, "creator_id", 1));
        assertSuccess(withSystem);
        Long realId = assertCreated(withSystem);
        assertFalse(realId == 999999L, "client id must be ignored");

        jdbc.update("UPDATE meta_rv_data SET note = 'secret' WHERE id = ?", realId);
        assertSuccess(post("/admin/meta-table/" + code + "/data/create", token, Map.of("name", "50%", "price", "3.00")));
        assertSuccess(post("/admin/meta-table/" + code + "/data/create", token, Map.of("name", "beta", "price", "1.00")));

        assertBusinessError(post("/admin/meta-table/" + code + "/data/create", token, Map.of("phnoe", "138")));
        assertBusinessError(post("/admin/meta-table/" + code + "/data/create", token, Map.of("note", "write")));
        Answer typoFilter = post("/admin/meta-table/" + code + "/data", token, Map.of("filters", Map.of("phnoe", "138")));
        assertBusinessError(typoFilter);
        assertBusinessError(post("/admin/meta-table/" + code + "/data", token, Map.of("filters", Map.of("phnoe", ""))));
        assertBusinessError(post("/admin/meta-table/" + code + "/data", token, Map.of("filters", Map.of("price", ""))));
        assertBusinessError(get("/admin/meta-table/" + code + "/export?filters=" +
                URLEncoder.encode("{\"price\":\"1\"}", StandardCharsets.UTF_8), token));
        assertBusinessError(post("/admin/meta-table/" + code + "/data", token, Map.of("filters", Map.of("note", ""))));
        assertBusinessError(post("/admin/meta-table/" + code + "/data", token, Map.of("filters", Map.of("note", "s"))));
        assertBusinessError(post("/admin/meta-table/" + code + "/data", token, Map.of("orderBy", "note")));

        JsonNode listRows = JSON.readTree(post("/admin/meta-table/" + code + "/data", token, Map.of("pageSize", 50)).body())
                .path("data").path("list");
        assertEquals(3, listRows.size());
        for (JsonNode row : listRows) {
            assertFalse(row.has("note"), "hidden field leaked in list: " + row);
        }

        JsonNode likeDefault = JSON.readTree(post("/admin/meta-table/" + code + "/data",
                token, Map.of("filters", Map.of("name", "ph"))).body()).path("data");
        assertEquals(1, likeDefault.path("total").asInt(), "STRING with null search_type must default to LIKE");
        JsonNode percentOnly = JSON.readTree(post("/admin/meta-table/" + code + "/data",
                token, Map.of("filters", Map.of("name", "%"))).body()).path("data");
        assertEquals(1, percentOnly.path("total").asInt(), "LIKE % wildcard must be escaped");

        Answer csv = get("/admin/meta-table/" + code + "/export", token);
        assertEquals(200, csv.status(), csv.body());
        assertTrue(csv.body().contains("余额"), csv.body());
        assertTrue(csv.body().contains("-12.50"), csv.body());
        assertFalse(csv.body().contains("'-12.50"), csv.body());
        assertFalse(csv.body().contains("secret"), "hidden field leaked in CSV export");

        Answer filteredCsv = get("/admin/meta-table/" + code + "/export?filters=" + URLEncoder.encode("{\"name\":\"50%\"}",
                StandardCharsets.UTF_8), token);
        assertEquals(200, filteredCsv.status(), filteredCsv.body());
        assertTrue(filteredCsv.body().contains("50%"), filteredCsv.body());
        assertFalse(filteredCsv.body().contains("alpha"), filteredCsv.body());

        Answer jsonExport = get("/admin/meta-table/" + code + "/export?format=JSON", token);
        assertEquals(200, jsonExport.status(), jsonExport.body());
        assertFalse(JSON.readTree(jsonExport.body()).get(0).has("note"));

        jdbc.update("DELETE FROM meta_rv_data");
        Answer roundTrip = importCsv(code, token, csv.body());
        assertSuccess(roundTrip);
        assertEquals(3, JSON.readTree(roundTrip.body()).path("data").path("success").asInt(), roundTrip.body());
        assertEquals(Integer.valueOf(3), jdbc.queryForObject("SELECT COUNT(*) FROM meta_rv_data", Integer.class));
        assertEquals(new java.math.BigDecimal("-12.50"), jdbc.queryForObject(
                "SELECT price FROM meta_rv_data WHERE name = 'alpha'", java.math.BigDecimal.class));

        MetaTable managed = new MetaTable();
        managed.setTableCode("rv_disabled");
        managed.setTableName("停用表");
        managed.setTablePrefix("meta_");
        managed.setStatus(1);
        Long disabledId = adminService.create(managed, new ArrayList<>(List.of(stringCol("name", 32))));
        adminService.findById(disabledId).setStatus(0);
        MetaTable patchEntity = adminService.findById(disabledId);
        patchEntity.setStatus(0);
        adminService.updateMeta(disabledId, patchEntity, 1L);
        String disToken = loginUser("rv_dis_user", 1, List.of("rv_disabled:list", "rv_disabled:add", "rv_disabled:edit",
                "rv_disabled:remove", "rv_disabled:export", "rv_disabled:import"));
        assertBusinessError(post("/admin/meta-table/rv_disabled/data", disToken, Map.of("pageSize", 10)));
        assertBusinessError(post("/admin/meta-table/rv_disabled/data/create", disToken, Map.of("name", "x")));
        assertBusinessError(put("/admin/meta-table/rv_disabled/data/1", disToken, Map.of("name", "x")));
        assertBusinessError(post("/admin/meta-table/rv_disabled/data/1/delete", disToken, Map.of()));
        assertBusinessError(get("/admin/meta-table/rv_disabled", disToken));
        assertBusinessError(get("/admin/meta-table/rv_disabled/export", disToken));
        assertBusinessError(importCsv("rv_disabled", disToken, "name\nx\n"));

        MetaColumn ref56 = new MetaColumn();
        ref56.setColumnCode("r".repeat(56));
        ref56.setColumnName("超长关联");
        ref56.setDataType(MetaColumnType.REFERENCE);
        ref56.setReferenceTable("meta_rv_cust");
        ref56.setReferenceColumn("id");
        ref56.setDisplayExpression("ref.name");
        assertThrowsRefLength(List.of(ref56));
    }

    private void assertThrowsRefLength(List<MetaColumn> cols) {
        MetaTable t = new MetaTable();
        t.setTableCode("rv_longref");
        t.setTableName("长编码");
        t.setTablePrefix("meta_");
        try {
            adminService.create(t, cols);
            throw new AssertionError("expected REFERENCE code length validation failure");
        } catch (com.lesofn.archforge.meta.table.api.errors.MetaTableException e) {
            assertTrue(String.valueOf(e.getErrorInfo().getMsg()).contains("55"), e.getErrorInfo().getMsg());
        }
    }

    @Test
    void csvRoundTripPreservesStringArraysJsonBooleansAndTimestampInstant() {
        MetaColumn tags = new MetaColumn();
        tags.setColumnCode("tags");
        tags.setColumnName("标签");
        tags.setDataType(MetaColumnType.ARRAY);
        tags.setArrayElementType("STRING");
        MetaColumn active = new MetaColumn();
        active.setColumnCode("active");
        active.setColumnName("启用");
        active.setDataType(MetaColumnType.BOOLEAN);
        MetaColumn payload = new MetaColumn();
        payload.setColumnCode("payload");
        payload.setColumnName("内容");
        payload.setDataType(MetaColumnType.JSON);
        MetaColumn happened = new MetaColumn();
        happened.setColumnCode("happened");
        happened.setColumnName("发生时间");
        happened.setDataType(MetaColumnType.TIMESTAMPTZ);
        createTable("rv_roundtrip", List.of(tags, active, payload, happened));
        String token = loginUser("rv_roundtrip_user", 1, List.of("rv_roundtrip:add", "rv_roundtrip:export",
                "rv_roundtrip:import"));
        List<String> values = List.of("comma,inside", "quote\"inside", "中文");
        assertSuccess(post("/admin/meta-table/rv_roundtrip/data/create", token, Map.of(
                "tags", values, "active", false, "payload", "{\"a\":1}", "happened", "2026-12-31T08:30:00+08:00")));

        Answer csv = get("/admin/meta-table/rv_roundtrip/export", token);
        assertEquals(200, csv.status(), csv.body());
        jdbc.update("DELETE FROM meta_rv_roundtrip");
        Answer imported = importCsv("rv_roundtrip", token, csv.body());
        assertSuccess(imported);
        assertEquals(1, JSON.readTree(imported.body()).path("data").path("success").asInt(), imported.body());
        assertEquals(0, JSON.readTree(imported.body()).path("data").path("failed").asInt(), imported.body());
        assertEquals(JSON.valueToTree(values), JSON.readTree(Objects.requireNonNull(jdbc.queryForObject(
                "SELECT to_json(tags)::text FROM meta_rv_roundtrip", String.class))));
        assertFalse(Objects.requireNonNull(jdbc.queryForObject("SELECT active FROM meta_rv_roundtrip", Boolean.class)));
        assertEquals(1, JSON.readTree(Objects.requireNonNull(jdbc.queryForObject(
                "SELECT payload::text FROM meta_rv_roundtrip", String.class))).path("a").asInt());
        assertTrue(Objects.requireNonNull(jdbc.queryForObject(
                "SELECT happened = TIMESTAMPTZ '2026-12-31T08:30:00+08:00' FROM meta_rv_roundtrip",
                Boolean.class)));
    }

    private static void assertReferenceDisplaysMasked(Answer answer, int expectedRows) {
        assertSuccess(answer);
        JsonNode rows = JSON.readTree(answer.body()).path("data").path("list");
        assertEquals(expectedRows, rows.size(), answer.body());
        for (JsonNode row : rows) {
            assertTrue(row.path("cust_id_display").isNull() || row.path("cust_id_display").isMissingNode(), row.toString());
        }
    }

    @Test
    void onlySelfInsertAndImportDefaultOwnersAndRejectExplicitHiddenWrites() {
        String token = loginUser("rv_owner_self", 5, List.of("rv_owner_visible:add", "rv_owner_visible:list",
                "rv_owner_visible:import", "rv_owner_hidden:add", "rv_owner_hidden:list", "rv_owner_hidden:import"));
        Long uid = jdbc.queryForObject("SELECT user_id FROM sys_user WHERE username = 'rv_owner_self'", Long.class);
        for (boolean hidden : new boolean[] {
                false, true
        }) {
            String code = hidden ? "rv_owner_hidden" : "rv_owner_visible";
            MetaColumn owner = new MetaColumn();
            owner.setColumnCode("owner_id");
            owner.setColumnName("负责人");
            owner.setDataType(MetaColumnType.INTEGER);
            owner.setOwnerColumn(true);
            owner.setRequired(true);
            owner.setNullable(false);
            owner.setHidden(hidden);
            MetaColumn name = stringCol("name", 64);
            name.setRequired(true);
            createTable(code, List.of(name, owner));

            Long id = assertCreated(post("/admin/meta-table/" + code + "/data/create", token, Map.of("name", "mine")));
            assertEquals(uid, jdbc.queryForObject("SELECT owner_id FROM meta_" + code + " WHERE id = ?", Long.class, id));
            Answer imported = importCsv(code, token, "name\nimported\n");
            assertSuccess(imported);
            assertEquals(1, JSON.readTree(imported.body()).path("data").path("success").asInt(), imported.body());
            assertEquals(uid, jdbc.queryForObject("SELECT owner_id FROM meta_" + code + " WHERE name = 'imported'",
                    Long.class));
            jdbc.update("INSERT INTO meta_" + code + "(name, owner_id, deleted) VALUES ('other', 999999, 0)");
            Answer list = post("/admin/meta-table/" + code + "/data", token, Map.of("pageSize", 20));
            assertSuccess(list);
            JsonNode rows = JSON.readTree(list.body()).path("data").path("list");
            assertEquals(2, rows.size(), list.body());
            if (hidden) {
                assertFalse(rows.get(0).has("owner_id"), list.body());
                Answer explicit = post("/admin/meta-table/" + code + "/data/create", token,
                        Map.of("name", "blocked", "owner_id", Objects.requireNonNull(uid)));
                assertBusinessError(explicit);
                assertTrue(messageOf(explicit).contains("已隐藏"), explicit.body());
                Answer explicitImport = importCsv(code, token, "name,owner_id\nblocked," + uid + "\n");
                assertSuccess(explicitImport);
                assertEquals(1, JSON.readTree(explicitImport.body()).path("data").path("failed").asInt(), explicitImport
                        .body());
            }
        }
    }

    @Test
    void hiddenNonNullFieldWithoutDefaultRejectsBeforeCreatingPhysicalTable() {
        String token = loginUser("rv_hidden_design", 1, List.of("meta-table:design"));
        Map<String, Object> hidden = columnPayload("secret", "内部字段", "STRING");
        hidden.put("nullable", false);
        hidden.put("hidden", true);

        Answer answer = post("/admin/meta-table/create", token,
                Map.of("tableCode", "rv_invalid_hidden", "tableName", "invalid", "columns", List.of(hidden)));

        assertBusinessError(answer);
        assertTrue(messageOf(answer).contains("secret"), answer.body());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM pg_tables WHERE tablename = 'meta_rv_invalid_hidden'",
                Integer.class));
    }

    @Test
    void putValidatesManagedHiddenFieldsAgainstTheRequestedWriteStateBeforeDdl() {
        execPhysicalTable("rv_hidden_managed");
        jdbc.execute("ALTER TABLE rv_hidden_managed ALTER COLUMN label SET NOT NULL");
        Long id = importService.importTable("rv_hidden_managed", "纳管隐藏字段", null, 1L);
        String token = loginUser("rv_hidden_put", 1, List.of("meta-table:design"));
        Map<String, Object> hidden = columnPayload("label", "label", "STRING");
        hidden.put("hidden", true);
        hidden.put("nullable", false);
        assertSuccess(put("/admin/meta-table/rv_hidden_managed", token,
                Map.of("tableName", "managed", "writeEnabled", false, "columns", List.of(hidden))));

        for (List<Map<String, Object>> columns : List.of(List.of(hidden), List.of(hidden, columnPayload("extra", "extra",
                "STRING")))) {
            Answer answer = put("/admin/meta-table/rv_hidden_managed", token,
                    Map.of("tableName", "managed", "writeEnabled", true, "columns", columns));
            assertBusinessError(answer);
            assertTrue(messageOf(answer).contains("label"), answer.body());
        }
        assertEquals(0, jdbc.queryForObject("SELECT write_enabled FROM sys_meta_table WHERE id = ?", Integer.class, id));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.columns " +
                "WHERE table_name = 'rv_hidden_managed' AND column_name = 'extra'", Integer.class));
    }

    @Test
    void csvHttpRoundTripPreservesFormulaPrefixesLiteralApostrophesAndWhitespace() {
        createTable("rv_csv_text", List.of(stringCol("name", 64)));
        String token = loginUser("rv_csv_text_user", 1, List.of("rv_csv_text:export", "rv_csv_text:import"));
        List<String> values = List.of("@handle", "=1+1", "+formula", "-formula", "'@literal", "'plain", "''twice",
                "  whitespace  ", "-12.50", "comma,quote\"");
        for (String value : values) {
            jdbc.update("INSERT INTO meta_rv_csv_text(name, deleted) VALUES (?, 0)", value);
        }
        Answer exported = get("/admin/meta-table/rv_csv_text/export", token);
        assertEquals(200, exported.status(), exported.body());
        jdbc.update("DELETE FROM meta_rv_csv_text");

        Answer imported = importCsv("rv_csv_text", token, exported.body());

        assertSuccess(imported);
        assertEquals(values.size(), JSON.readTree(imported.body()).path("data").path("success").asInt(), imported.body());
        assertEquals(values, jdbc.queryForList("SELECT name FROM meta_rv_csv_text ORDER BY id", String.class));
    }

    private void assertExcelReferenceDisplays(String token, boolean ownVisible) throws Exception {
        byte[] bytes = Objects.requireNonNull(client().get().uri("/admin/meta-table/rv_ord/export?format=EXCEL")
                .header("Authorization", "Bearer " + token).retrieve().body(byte[].class));
        javax.xml.parsers.DocumentBuilderFactory factory = javax.xml.parsers.DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        StringBuilder text = new StringBuilder();
        int rowCount = 0;
        java.nio.file.Path file = java.nio.file.Files.createTempFile("meta-xlsx-test-", ".xlsx");
        try {
            java.nio.file.Files.write(file, bytes);
            // Read the central directory: fastexcel writes streaming Zip64 local headers.
            try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(file.toFile())) {
                java.util.Enumeration<? extends java.util.zip.ZipEntry> entries = zip.entries();
                while (entries.hasMoreElements()) {
                    java.util.zip.ZipEntry entry = entries.nextElement();
                    if (!entry.isDirectory() && entry.getName().endsWith(".xml")) {
                        try (java.io.InputStream in = zip.getInputStream(entry)) {
                            org.w3c.dom.Document document = factory.newDocumentBuilder().parse(in);
                            text.append(document.getDocumentElement().getTextContent()).append('\n');
                            rowCount += document.getElementsByTagNameNS(
                                    "http://schemas.openxmlformats.org/spreadsheetml/2006/main", "row").getLength();
                        }
                    }
                }
            }
        } finally {
            java.nio.file.Files.deleteIfExists(file);
        }
        assertEquals(3, rowCount, "header and both source rows must remain in the XLSX export");
        assertEquals(ownVisible, text.toString().contains("甲公司"), text.toString());
        assertFalse(text.toString().contains("乙公司"), text.toString());
    }

    private static String messageOf(Answer answer) {
        JsonNode node = JSON.readTree(answer.body());
        JsonNode msg = node.path("message");
        return msg.isMissingNode() || msg.isNull() ? node.path("detail").asString(answer.body()) : msg.asString();
    }

    private MetaTable createTable(String code, List<MetaColumn> columns) {
        MetaTable table = new MetaTable();
        table.setTableCode(code);
        table.setTableName(code);
        table.setTablePrefix("meta_");
        table.setStatus(1);
        adminService.create(table, columns);
        return table;
    }

    private void execPhysicalTable(String name) {
        jdbc.execute("DROP TABLE IF EXISTS \"" + name + "\"");
        jdbc.execute("CREATE TABLE \"" + name + "\" (id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY, " +
                "label VARCHAR(64), creator_id BIGINT, create_time TIMESTAMP, updater_id BIGINT, " +
                "update_time TIMESTAMP, deleted INT NOT NULL DEFAULT 0)");
    }

    private static MetaColumn stringCol(String code, int length) {
        MetaColumn column = new MetaColumn();
        column.setColumnCode(code);
        column.setColumnName(code.equals("name") ? "名称" : code);
        column.setDataType(MetaColumnType.STRING);
        column.setLength(length);
        column.setNullable(true);
        column.setRequired(false);
        column.setSearchable(false);
        column.setListVisible(true);
        return column;
    }

    private static Map<String, Object> columnPayload(String code, String name, String type) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("columnCode", code);
        m.put("columnName", name);
        m.put("dataType", type);
        m.put("length", 64);
        m.put("nullable", true);
        m.put("required", false);
        return m;
    }

    private String loginUser(String username, int dataScope, List<String> permissions) {
        Long role = jdbc.queryForObject("INSERT INTO sys_role(role_name,role_key,role_sort,data_scope,status,deleted) " +
                "VALUES (?, ?,9,?,1,0) RETURNING role_id", Long.class, username, username, dataScope);
        for (String permission : permissions) {
            Long menu = jdbc.queryForObject("INSERT INTO sys_menu(menu_name,menu_type,is_button,permission,status,deleted) " +
                    "VALUES (?,1,1,?,1,0) RETURNING menu_id", Long.class, permission, permission);
            jdbc.update("INSERT INTO sys_role_menu(role_id,menu_id) VALUES (?,?)", role, menu);
        }
        SysUser user = new SysUser();
        user.setUsername(username);
        user.setNickname(username);
        user.setEmail(username + "@example.com");
        user.assignRole(Objects.requireNonNull(role));
        user.prepareForCreate(passwordEncoder.encode(PASSWORD));
        users.create(user);
        Answer login = post("/admin/auth/login", null, Map.of("username", username, "password", PASSWORD));
        assertSuccess(login);
        return JSON.readTree(login.body()).path("data").path("accessToken").asString();
    }

    private Answer importCsv(String table, String token, String csv) {
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("file", new ByteArrayResource(csv.getBytes(StandardCharsets.UTF_8)) {
            @Override
            public String getFilename() { return "rows.csv"; }
        });
        return client().post().uri("/admin/meta-table/" + table + "/import?format=CSV")
                .header("Authorization", "Bearer " + token).contentType(MediaType.MULTIPART_FORM_DATA).body(body)
                .exchange((sent, response) -> new Answer(response.getStatusCode().value(), new String(response.getBody()
                        .readAllBytes(), StandardCharsets.UTF_8)));
    }

    private static Long assertCreated(Answer answer) {
        assertSuccess(answer);
        return JSON.readTree(answer.body()).path("data").asLong();
    }

    private static void assertSuccess(Answer answer) {
        assertEquals(200, answer.status(), answer.body());
        assertEquals(0, JSON.readTree(answer.body()).path("code").asInt(), answer.body());
    }

    private static void assertBusinessError(Answer answer) {
        assertEquals(200, answer.status(), answer.body());
        assertTrue(JSON.readTree(answer.body()).path("code").asInt() != 0, answer.body());
    }

    private record Answer(int status, String body) {
    }

    private RestClient client() {
        return RestClient.builder().baseUrl("http://localhost:" + port).build();
    }

    private Answer get(String path, @Nullable String token) {
        RestClient.RequestHeadersSpec<?> req = client().get().uri(java.net.URI.create("http://localhost:" + port + path));
        if (token != null) {
            req = req.header("Authorization", "Bearer " + token);
        }
        return req.exchange((request, response) -> new Answer(response.getStatusCode().value(), new String(response.getBody()
                .readAllBytes(), StandardCharsets.UTF_8)));
    }

    private Answer post(String path, @Nullable String token, Object body) {
        RestClient.RequestBodySpec request = client().post().uri(path).contentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return request.body(body).exchange((sent, response) -> new Answer(response.getStatusCode().value(), new String(response
                .getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }

    private Answer put(String path, String token, Object body) {
        return client().put().uri(path).header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                .body(body).exchange((sent, response) -> new Answer(response.getStatusCode().value(), new String(response
                        .getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }

    private Answer patch(String path, String token, Object body) {
        return client().patch().uri(path).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).body(body)
                .exchange((sent, response) -> new Answer(response.getStatusCode().value(), new String(response.getBody()
                        .readAllBytes(), StandardCharsets.UTF_8)));
    }

    private Answer delete(String path, String token) {
        return client().delete().uri(path).header("Authorization", "Bearer " + token)
                .exchange((sent, response) -> new Answer(response.getStatusCode().value(), new String(response.getBody()
                        .readAllBytes(), StandardCharsets.UTF_8)));
    }

}
