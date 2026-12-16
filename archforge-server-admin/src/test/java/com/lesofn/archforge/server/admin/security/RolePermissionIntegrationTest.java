package com.lesofn.archforge.server.admin.security;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.lesofn.archforge.common.persistence.testsupport.AbstractIntegrationTest;
import com.lesofn.archforge.server.admin.Application;
import com.lesofn.archforge.user.api.domain.SysUser;
import com.lesofn.archforge.user.api.service.SysUserService;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * An account that is not the super admin gets exactly what its role grants: a role with {@code system:user:list} lists
 * users and nothing else. Every admin controller used to answer 403 to it, whatever the role said.
 */
@SpringBootTest(classes = Application.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Tag("slow")
class RolePermissionIntegrationTest extends AbstractIntegrationTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private SysUserService sysUserService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void aRoleGrantsItsPermissionsAndNothingElse() throws Exception {
        Long roleId = jdbcTemplate.queryForObject("INSERT INTO sys_role (role_name, role_key, role_sort, data_scope, " +
                "status, deleted) VALUES ('user viewer', 'user-viewer', 9, 1, 1, 0) RETURNING role_id", Long.class);
        jdbcTemplate.update("INSERT INTO sys_role_menu (role_id, menu_id) SELECT ?, menu_id FROM sys_menu " +
                "WHERE permission = 'system:user:list' AND deleted = 0", roleId);
        SysUser viewer = new SysUser();
        viewer.setUsername("user.viewer");
        viewer.setNickname("viewer");
        viewer.setEmail("user.viewer@example.com");
        viewer.assignRole(java.util.Objects.requireNonNull(roleId));
        viewer.prepareForCreate(passwordEncoder.encode("Viewer-Passw0rd"));
        sysUserService.create(viewer);

        JsonNode login = OBJECT_MAPPER.readTree(post("/admin/auth/login", null,
                Map.of("username", "user.viewer", "password", "Viewer-Passw0rd")).body());
        assertEquals(0, login.get("code").asInt(), login.toString());
        String token = login.get("data").get("accessToken").asString();

        Answer users = post("/admin/user", token, Map.of("currentPage", 1, "pageSize", 5));
        assertEquals(200, users.status(), users.body());
        assertEquals(0, OBJECT_MAPPER.readTree(users.body()).get("code").asInt(), users.body());

        assertEquals(403, post("/admin/role", token, Map.of("currentPage", 1, "pageSize", 5)).status());
        assertEquals(403, post("/admin/user/create", token, Map.of("username", "x.y", "nickname", "x",
                "password", "Xy-Passw0rd1")).status());
    }

    private record Answer(int status, String body) {
    }

    private Answer post(String path, @Nullable String token, Map<String, Object> body) {
        RestClient.RequestBodySpec spec = RestClient.builder().baseUrl("http://localhost:" + port).build().post()
                .uri(path).contentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            spec.header("Authorization", "Bearer " + token);
        }
        return spec.body(body).exchange((request, response) -> new Answer(response.getStatusCode().value(), new String(response
                .getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }
}
