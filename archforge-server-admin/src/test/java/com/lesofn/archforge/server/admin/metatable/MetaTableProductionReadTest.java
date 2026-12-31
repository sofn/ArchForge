package com.lesofn.archforge.server.admin.metatable;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.lesofn.archforge.common.persistence.testsupport.AbstractIntegrationTest;
import com.lesofn.archforge.server.admin.Application;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.JsonNode;

@SpringBootTest(classes = Application.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "arch-forge.designer.enabled=false")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class MetaTableProductionReadTest extends AbstractIntegrationTest {
    private static final String FIXTURE_PASSWORD = "Fixture-7!" + java.util.UUID.randomUUID();
    @org.springframework.beans.factory.annotation.Autowired
    private com.lesofn.archforge.user.api.service.SysUserService fixtureUsers;
    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.security.crypto.password.PasswordEncoder fixtureEncoder;

    @LocalServerPort
    private int port;
    @Autowired
    private JdbcTemplate jdbc;
    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void runtimeReadsEnabledDefinitionsWithDesignerDisabled() throws Exception {
        fixtureUsers.updatePassword(1L, fixtureEncoder.encode(FIXTURE_PASSWORD));
        jdbc.update("INSERT INTO sys_meta_table(table_code,table_name,status,deleted) VALUES " +
                "('prod_read_enabled','Enabled',1,0),('prod_read_disabled','Disabled',0,0),('prod_read_deleted','Deleted',1,1)");
        jdbc.update("INSERT INTO sys_meta_table_column(table_id,column_code,column_name,data_type) " +
                "SELECT id,'name','Name','STRING' FROM sys_meta_table WHERE table_code='prod_read_enabled'");
        Answer login = post("/admin/auth/login", null, Map.of("username", "admin", "password", FIXTURE_PASSWORD));
        String token = JSON.readTree(login.body()).get("data").get("accessToken").asString();
        Answer list = post("/admin/meta-table", token, Map.of("keyword", "prod_read", "pageSize", 100000));
        JsonNode data = JSON.readTree(list.body()).get("data");
        assertEquals(1, data.get("total").asInt(), list.body());
        assertEquals(200, data.get("pageSize").asInt());
        assertEquals("prod_read_enabled", data.get("list").get(0).get("tableCode").asString());
        JsonNode detail = JSON.readTree(get("/admin/meta-table/prod_read_enabled", token).body());
        assertEquals(0, detail.get("code").asInt(), detail.toString());
        assertEquals("name", detail.get("data").get("columns").get(0).get("columnCode").asString());
        assertFalse(JSON.readTree(get("/admin/meta-table/prod_read_disabled", token).body()).get("code").asInt() == 0);
        assertEquals(405, post("/admin/meta-table/create", token, Map.of()).status());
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

    private Answer post(String path, @Nullable String token, Map<String, Object> body) {
        RestClient.RequestBodySpec request = client().post().uri(path).contentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return request.body(body).exchange((req, response) -> new Answer(response.getStatusCode().value(), new String(response
                .getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }
}
