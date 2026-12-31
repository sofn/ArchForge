package com.lesofn.archforge.server.web.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.lesofn.archforge.server.web.AbstractWebIntegrationTest;
import com.lesofn.archforge.server.web.Application;
import com.lesofn.archforge.user.api.domain.SysUser;
import com.lesofn.archforge.user.api.service.SysUserService;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(classes = Application.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "arch-forge.mock-auth.enabled=false", "arch-forge.register.enabled=true"
        })
class WebRegistrationIntegrationTest extends AbstractWebIntegrationTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private StringRedisTemplate redis;
    @Autowired
    private SysUserService users;

    @Test
    void verifiedSelfRegistrationEstablishesTheChosenPasswordAndImmediatelyAllowsOrdinaryRequests() {
        String previous = Objects.requireNonNull(jdbc.queryForObject(
                "SELECT config_value FROM sys_config WHERE config_key = 'sys.account.registerUser'", String.class));
        jdbc.update("UPDATE sys_config SET config_value = 'true' WHERE config_key = 'sys.account.registerUser'");
        String email = "registration." + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        String password = "Owner-7!" + UUID.randomUUID();
        redis.opsForValue().set("verification:code:register:" + email, "654321", Duration.ofMinutes(5));
        try {
            JsonNode registered = send(HttpMethod.POST, "/web/register", null,
                    Map.of("email", email, "password", password, "confirmPassword", password, "code", "654321"));
            assertEquals(0, registered.path("code").asInt(), registered.toString());
            JsonNode login = registered.path("data");
            assertFalse(login.path("passwordChangeRequired").asBoolean(), login.toString());
            SysUser persisted = users.findByEmail(email).orElseThrow();
            assertFalse(persisted.isPasswordChangeRequired());
            String access = login.path("accessToken").asString();
            assertEquals(0, send(HttpMethod.GET, "/web/articles", access, Map.of()).path("code").asInt());
            assertEquals(0, send(HttpMethod.GET, "/web/user/articles", access, Map.of()).path("code").asInt());
            JsonNode profile = send(HttpMethod.GET, "/web/user/profile", access, Map.of());
            assertEquals(0, profile.path("code").asInt(), profile.toString());
            assertFalse(profile.path("data").path("passwordChangeRequired").asBoolean());
            assertEquals(0, send(HttpMethod.PUT, "/web/user/profile", access,
                    Map.of("nickname", "registered owner", "avatar", "")).path("code").asInt());
            assertEquals("registered owner", users.findById(persisted.getUserId()).orElseThrow().getNickname());
        } finally {
            jdbc.update("UPDATE sys_config SET config_value = ? WHERE config_key = 'sys.account.registerUser'", previous);
            redis.delete("verification:code:register:" + email);
        }
    }

    private JsonNode send(HttpMethod method, String path, @Nullable String token, Map<String, ?> body) {
        RestClient.RequestBodySpec spec = restClient().method(method).uri(path).contentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            spec.header("Authorization", "Bearer " + token);
        }
        return spec.body(body).exchange((request, response) -> JSON.readTree(new String(response.getBody()
                .readAllBytes(), StandardCharsets.UTF_8)));
    }
}
