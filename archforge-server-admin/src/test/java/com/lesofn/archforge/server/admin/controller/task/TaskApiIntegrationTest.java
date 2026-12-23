package com.lesofn.archforge.server.admin.controller.task;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.lesofn.archforge.common.error.SystemErrorCode;
import com.lesofn.archforge.common.persistence.testsupport.AbstractIntegrationTest;
import com.lesofn.archforge.server.admin.Application;
import com.lesofn.archforge.task.api.errors.TaskErrorCode;
import com.lesofn.archforge.user.api.domain.SysUser;
import com.lesofn.archforge.user.api.service.SysUserService;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * The task module over HTTP, the way a business module should be tested once: permission, validation, the entity's
 * rules answering with their own codes, the data scope on reads and on commands, the stale-editor conflict, the
 * double-submit guard.
 */
@SpringBootTest(classes = Application.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Tag("slow")
class TaskApiIntegrationTest extends AbstractIntegrationTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final String PASSWORD = "Task-Passw0rd";
    private static final int ALL = 1;
    private static final int ONLY_SELF = 5;

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private SysUserService sysUserService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void aTaskRoleWorksInsideItsDataScopeAndEveryRuleAnswersWithItsOwnCode() throws Exception {
        long selfOnly = role("task-self", ONLY_SELF, "task:%");
        long listOnly = role("task-reader", ALL, "task:list");
        long zhangUid = user("task.zhang", selfOnly, 101L);
        user("task.li", selfOnly, 102L);
        user("task.reader", listOnly, 101L);
        String zhang = login("task.zhang");
        String li = login("task.li");
        String reader = login("task.reader");
        String marker = "it-task-" + System.nanoTime();

        // permission and validation come first
        assertEquals(403, send(HttpMethod.POST, "/admin/task/create", reader, Map.of("title", marker)).status());
        assertEquals(400, send(HttpMethod.POST, "/admin/task/create", zhang, Map.of("title", "")).status());

        long mine = data(send(HttpMethod.POST, "/admin/task/create", zhang, Map.of("title", marker + " zhang"))).asLong();
        long theirs = data(send(HttpMethod.POST, "/admin/task/create", li, Map.of("title", marker + " li"))).asLong();

        // the same body again within the interval is a repeat, not a second task
        assertEquals(SystemErrorCode.E_DUPLICATE_REQUEST.getCode(), code(send(HttpMethod.POST, "/admin/task/create", zhang,
                Map.of("title", marker + " zhang"))));

        // data scope: "only self" sees its own row with the owner's name; "all" sees both
        JsonNode zhangPage = data(send(HttpMethod.POST, "/admin/task", zhang, Map.of("title", marker)));
        assertEquals(1, zhangPage.get("total").asInt(), zhangPage.toString());
        assertEquals(zhangUid, zhangPage.get("list").get(0).get("uid").asLong());
        assertEquals("task.zhang", zhangPage.get("list").get(0).get("ownerName").asString());
        assertEquals(2, data(send(HttpMethod.POST, "/admin/task", reader, Map.of("title", marker))).get("total").asInt());

        // ... and a command on a row outside the scope reads as "not found"
        assertEquals(TaskErrorCode.TASK_NOT_EXISTS.getCode(), code(send(HttpMethod.POST, "/admin/task/start", zhang, Map.of(
                "id", theirs))));

        // the entity's rules
        assertEquals(TaskErrorCode.TASK_STATUS_TRANSITION_INVALID.getCode(), code(send(HttpMethod.POST,
                "/admin/task/complete", zhang, Map.of("id", mine))));
        assertEquals(TaskErrorCode.TASK_OWNER_NOT_FOUND.getCode(), code(send(HttpMethod.POST, "/admin/task/create", zhang,
                Map.of("title", marker + " orphan", "uid", 987654321))));

        // an editor that loaded an older version loses; the one with the current version wins
        long version = zhangPage.get("list").get(0).get("version").asLong();
        assertEquals(TaskErrorCode.TASK_VERSION_CONFLICT.getCode(), code(send(HttpMethod.PUT, "/admin/task/update", zhang,
                Map.of("id", mine, "version", version + 7, "title", marker + " late"))));
        assertEquals(0, code(send(HttpMethod.PUT, "/admin/task/update", zhang, Map.of("id", mine, "version", version,
                "title", marker + " renamed"))));
    }

    private long role(String key, int dataScope, String permissionLike) {
        Long roleId = jdbcTemplate.queryForObject("INSERT INTO sys_role (role_name, role_key, role_sort, data_scope, " +
                "status, deleted) VALUES (?, ?, 9, ?, 1, 0) RETURNING role_id", Long.class, key, key, dataScope);
        jdbcTemplate.update("INSERT INTO sys_role_menu (role_id, menu_id) SELECT ?, menu_id FROM sys_menu " +
                "WHERE permission LIKE ? AND deleted = 0", roleId, permissionLike);
        return Objects.requireNonNull(roleId);
    }

    private long user(String username, long roleId, long deptId) {
        SysUser user = new SysUser();
        user.setUsername(username);
        user.setNickname(username);
        user.setEmail(username + "@example.com");
        user.setDeptId(deptId);
        user.assignRole(roleId);
        user.prepareForCreate(passwordEncoder.encode(PASSWORD));
        return sysUserService.create(user).getUserId();
    }

    private String login(String username) throws Exception {
        JsonNode login = OBJECT_MAPPER.readTree(send(HttpMethod.POST, "/admin/auth/login", null, Map.of("username", username,
                "password", PASSWORD)).body());
        assertEquals(0, login.get("code").asInt(), login.toString());
        return login.get("data").get("accessToken").asString();
    }

    private static JsonNode data(Answer answer) throws Exception {
        JsonNode body = OBJECT_MAPPER.readTree(answer.body());
        assertEquals(0, body.get("code").asInt(), answer.body());
        return body.get("data");
    }

    private static int code(Answer answer) throws Exception {
        return OBJECT_MAPPER.readTree(answer.body()).get("code").asInt();
    }

    private record Answer(int status, String body) {
    }

    private Answer send(HttpMethod method, String path, @Nullable String token, Map<String, Object> body) {
        RestClient.RequestBodySpec spec = RestClient.builder().baseUrl("http://localhost:" + port).build().method(method)
                .uri(path).contentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            spec.header("Authorization", "Bearer " + token);
        }
        return spec.body(body).exchange((request, response) -> new Answer(response.getStatusCode().value(), new String(response
                .getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }
}
