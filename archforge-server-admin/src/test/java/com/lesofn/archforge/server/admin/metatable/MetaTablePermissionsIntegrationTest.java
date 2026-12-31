package com.lesofn.archforge.server.admin.metatable;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lesofn.archforge.common.persistence.testsupport.AbstractIntegrationTest;
import com.lesofn.archforge.meta.table.api.domain.MetaColumn;
import com.lesofn.archforge.meta.table.api.domain.MetaColumnType;
import com.lesofn.archforge.meta.table.api.domain.MetaTable;
import com.lesofn.archforge.meta.table.api.service.MetaTableAdminService;
import com.lesofn.archforge.server.admin.Application;
import com.lesofn.archforge.user.api.domain.SysUser;
import com.lesofn.archforge.user.api.service.SysUserService;
import java.nio.charset.StandardCharsets;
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

/** The real Admin HTTP interceptor/aspect cannot turn table A or designer grants into table B access. */
@SpringBootTest(classes = Application.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "arch-forge.designer.enabled=true")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class MetaTablePermissionsIntegrationTest extends AbstractIntegrationTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String ALLOWED = "permissions_z";
    private static final String HIDDEN = "permissions_a";
    private static final String DISABLED = "permissions_d";
    private static final String PASSWORD = "Meta-Passw0rd1";

    @LocalServerPort
    private int port;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private SysUserService users;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private MetaTableAdminService designer;

    @Test
    void everyRuntimeActionIsBoundToItsTargetTableAndDesignerReadsStaySeparate() {
        createTable(ALLOWED);
        createTable(HIDDEN);
        Long disabledId = createTable(DISABLED);
        jdbc.update("UPDATE sys_meta_table SET status=0 WHERE id=?", disabledId);
        String viewer = loginUser("meta.permission.viewer", List.of(ALLOWED + ":list", ALLOWED + ":add", ALLOWED + ":edit",
                ALLOWED + ":remove", ALLOWED + ":import", ALLOWED + ":export"));
        String designerToken = loginUser("meta.permission.designer", List.of("meta-table:design"));
        String platform = loginUser("meta.permission.platform", List.of("*"));
        String importer = loginUser("meta.permission.importer", List.of(ALLOWED + ":list", ALLOWED + ":import"));

        Answer catalog = post("/admin/meta-table", viewer, Map.of("keyword", "permissions_", "pageSize", 1));
        assertSuccess(catalog);
        JsonNode page = JSON.readTree(catalog.body()).path("data");
        assertEquals(1, page.path("total").asInt(), catalog.body());
        assertEquals(ALLOWED, page.path("list").get(0).path("tableCode").asString(), catalog.body());
        assertFalse(page.path("list").get(0).hasNonNull("id"), catalog.body());
        Answer definition = get("/admin/meta-table/" + ALLOWED, viewer);
        assertSuccess(definition);
        JsonNode runtime = JSON.readTree(definition.body()).path("data");
        assertFalse(runtime.hasNonNull("id"), definition.body());
        assertFalse(runtime.path("columns").get(0).hasNonNull("id"), definition.body());
        assertFalse(runtime.path("columns").get(0).hasNonNull("tableId"), definition.body());

        Answer created = post("/admin/meta-table/" + ALLOWED + "/data/create", viewer, Map.of("name", "created"));
        assertSuccess(created);
        long id = JSON.readTree(created.body()).path("data").asLong();
        assertSuccess(post("/admin/meta-table/" + ALLOWED + "/data", viewer, Map.of()));
        assertSuccess(put("/admin/meta-table/" + ALLOWED + "/data/" + id, viewer, Map.of("name", "updated")));
        Answer exported = get("/admin/meta-table/" + ALLOWED + "/export?format=CSV", viewer);
        assertEquals(200, exported.status(), exported.body());
        assertTrue(exported.body().contains("updated"), exported.body());
        assertSuccess(importRows(ALLOWED, viewer));
        assertSuccess(post("/admin/meta-table/" + ALLOWED + "/data/" + id + "/delete", viewer, Map.of()));

        assertEquals(403, get("/admin/meta-table/" + HIDDEN, viewer).status());
        assertEquals(403, post("/admin/meta-table/" + HIDDEN + "/data", viewer, Map.of()).status());
        assertEquals(403, post("/admin/meta-table/" + HIDDEN + "/data/create", viewer, Map.of("name", "blocked")).status());
        assertEquals(403, put("/admin/meta-table/" + HIDDEN + "/data/1", viewer, Map.of("name", "blocked")).status());
        assertEquals(403, post("/admin/meta-table/" + HIDDEN + "/data/1/delete", viewer, Map.of()).status());
        assertEquals(403, get("/admin/meta-table/" + HIDDEN + "/export?format=CSV", viewer).status());
        assertEquals(403, importRows(HIDDEN, viewer).status());
        assertEquals(403, post("/admin/meta-table/" + ALLOWED + "/data/create", importer, Map.of("name", "blocked")).status());
        assertSuccess(importRows(ALLOWED, importer));

        assertEquals(403, post("/admin/meta-table/" + ALLOWED + "/data/create", designerToken, Map.of("name", "blocked"))
                .status());
        assertEquals(403, get("/admin/meta-table/" + ALLOWED, designerToken).status());
        assertEquals(403, post("/admin/meta-table/designer/list", viewer, Map.of()).status());
        Answer designCatalog = post("/admin/meta-table/designer/list", designerToken,
                Map.of("keyword", "permissions_", "pageSize", 100));
        assertSuccess(designCatalog);
        assertEquals(3, JSON.readTree(designCatalog.body()).path("data").path("total").asInt(), designCatalog.body());
        assertSuccess(get("/admin/meta-table/" + DISABLED + "/definition", designerToken));
        assertSuccess(get("/admin/meta-table/" + HIDDEN, platform));
        assertSuccess(post("/admin/meta-table/" + HIDDEN + "/data/create", platform, Map.of("name", "platform")));
        assertTrue(JSON.readTree(get("/admin/meta-table/" + DISABLED, platform).body()).path("code").asInt() != 0);
    }

    private Long createTable(String code) {
        MetaTable table = new MetaTable();
        table.setTableCode(code);
        table.setTableName(code);
        table.setTablePrefix("meta_");
        table.setStatus(1);
        MetaColumn column = new MetaColumn();
        column.setColumnCode("name");
        column.setColumnName("Name");
        column.setDataType(MetaColumnType.STRING);
        column.setLength(64);
        column.setNullable(true);
        column.setRequired(false);
        return designer.create(table, List.of(column));
    }

    private String loginUser(String username, List<String> permissions) {
        Long role = jdbc.queryForObject("INSERT INTO sys_role(role_name,role_key,role_sort,data_scope,status,deleted) " +
                "VALUES (?, ?,9,1,1,0) RETURNING role_id", Long.class, username, username);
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

    private static void assertSuccess(Answer answer) {
        assertEquals(200, answer.status(), answer.body());
        assertEquals(0, JSON.readTree(answer.body()).path("code").asInt(), answer.body());
    }

    private record Answer(int status, String body) {
    }

    private RestClient client() {
        return RestClient.builder().baseUrl("http://localhost:" + port).build();
    }

    private Answer get(String path, String token) {
        return client().get().uri(path).header("Authorization", "Bearer " + token).exchange((request,
                response) -> new Answer(response.getStatusCode().value(), new String(response.getBody()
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

    private Answer importRows(String table, String token) {
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("file", new ByteArrayResource("name\nimported\n".getBytes(StandardCharsets.UTF_8)) {
            @Override
            public String getFilename() { return "rows.csv"; }
        });
        return client().post().uri("/admin/meta-table/" + table + "/import?format=CSV")
                .header("Authorization", "Bearer " + token).contentType(MediaType.MULTIPART_FORM_DATA).body(body)
                .exchange((sent, response) -> new Answer(response.getStatusCode().value(), new String(response.getBody()
                        .readAllBytes(), StandardCharsets.UTF_8)));
    }
}
