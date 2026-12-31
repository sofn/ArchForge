package com.lesofn.archforge.server.web.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lesofn.archforge.server.web.AbstractWebIntegrationTest;
import com.lesofn.archforge.server.web.Application;
import com.lesofn.archforge.user.api.domain.SysUser;
import com.lesofn.archforge.user.api.service.SysUserService;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(classes = Application.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "arch-forge.login.password-expiry-days=1", "arch-forge.security.trusted-proxies=127.0.0.1,::1",
                "arch-forge.mock-auth.enabled=false",
                "spring.threads.virtual.enabled=false", "server.tomcat.threads.max=1", "server.tomcat.threads.min-spare=1"
        })
class WebPasswordLifecycleIntegrationTest extends AbstractWebIntegrationTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final AtomicInteger CLIENT_IP = new AtomicInteger();
    @Autowired
    private SysUserService users;
    @Autowired
    private PasswordEncoder encoder;

    @ParameterizedTest
    @ValueSource(strings = {
            "new", "reset", "expired"
    })
    void restrictedLoginProfileRefreshAndDirectApisRequireVerifiedPasswordChange(String condition) {
        SysUser user = new SysUser();
        user.setUsername("web.security." + UUID.randomUUID().toString().substring(0, 8));
        user.setNickname("Web lifecycle fixture");
        user.prepareForCreate(encoder.encode("Old-Passw0rd"));
        if (!condition.equals("new")) {
            user.changePassword(java.util.Objects.requireNonNull(user.getPassword()));
        }
        users.create(user);
        if (condition.equals("reset")) {
            users.resetPassword(user.getUserId(), encoder.encode("Old-Passw0rd"));
        } else if (condition.equals("expired")) {
            user.setPasswordChangedAt(LocalDateTime.now(ZoneOffset.UTC).minusDays(2));
            users.update(user);
        }
        JsonNode login = send(HttpMethod.POST, "/web/login", null,
                Map.of("username", user.getUsername(), "password", "Old-Passw0rd")).path("data");
        assertTrue(login.path("passwordChangeRequired").asBoolean(), login.toString());
        String access = login.path("accessToken").asString();
        assertEquals(10609, send(HttpMethod.GET, "/web/categories", access, Map.of()).path("code").asInt());
        assertEquals(0, send(HttpMethod.GET, "/web/categories", null, Map.of()).path("code").asInt());
        assertAnonymousPrivateRequestsAreRefused();
        JsonNode profile = send(HttpMethod.GET, "/web/user/profile", access, Map.of());
        assertEquals(0, profile.path("code").asInt(), profile.toString());
        assertTrue(profile.path("data").path("passwordChangeRequired").asBoolean());
        assertEquals(10609, send(HttpMethod.PUT, "/web/user/profile", access, Map.of("nickname", "forbidden", "avatar", ""))
                .path("code").asInt());
        assertEquals(10609, send(HttpMethod.POST, "/web/refresh-token", null,
                Map.of("refreshToken", login.path("refreshToken").asString())).path("code").asInt());
        SysUser beforeUnchanged = users.findById(user.getUserId()).orElseThrow();
        JsonNode unchanged = send(HttpMethod.POST, "/web/user/change-password", access,
                Map.of("oldPassword", "Old-Passw0rd", "newPassword", "Old-Passw0rd", "confirmPassword", "Old-Passw0rd"));
        assertEquals(10610, unchanged.path("code").asInt(), unchanged.toString());
        SysUser afterUnchanged = users.findById(user.getUserId()).orElseThrow();
        assertEquals(beforeUnchanged.getPassword(), afterUnchanged.getPassword());
        assertEquals(beforeUnchanged.getPasswordChangedAt(), afterUnchanged.getPasswordChangedAt());
        assertEquals(beforeUnchanged.isPasswordChangeRequired(), afterUnchanged.isPasswordChangeRequired());
        assertEquals(0, send(HttpMethod.GET, "/web/user/profile", access, Map.of()).path("code").asInt());
        assertEquals(10609, send(HttpMethod.GET, "/web/categories", access, Map.of()).path("code").asInt());
        JsonNode changed = send(HttpMethod.POST, "/web/user/change-password", access,
                Map.of("oldPassword", "Old-Passw0rd", "newPassword", "New-Passw0rd", "confirmPassword", "New-Passw0rd"));
        assertEquals(0, changed.path("code").asInt(), changed.toString());
        assertEquals(401, send(HttpMethod.GET, "/web/user/profile", access, Map.of()).path("code").asInt());
        assertAnonymousPrivateRequestsAreRefused();
        JsonNode personal = send(HttpMethod.POST, "/web/login", null,
                Map.of("username", user.getUsername(), "password", "New-Passw0rd")).path("data");
        assertFalse(personal.path("passwordChangeRequired").asBoolean());
        assertEquals(0, send(HttpMethod.PUT, "/web/user/profile", personal.path("accessToken").asString(),
                Map.of("nickname", "personal nickname", "avatar", "")).path("code").asInt());
    }

    @Test
    void disabledSessionCannotLeakIdentityToTheNextAnonymousRequestOnTheOnlyWorker() {
        String password = "Fixture-" + UUID.randomUUID() + "Aa1";
        SysUser user = new SysUser().setUsername("disabled." + UUID.randomUUID()).setNickname("unchanged");
        user.prepareForCreate(encoder.encode(password));
        user.changePassword(java.util.Objects.requireNonNull(user.getPassword()));
        users.create(user);
        String access = send(HttpMethod.POST, "/web/login", null,
                Map.of("username", user.getUsername(), "password", password)).path("data").path("accessToken").asString();
        user.disable();
        users.update(user);
        assertFalse(send(HttpMethod.GET, "/web/user/profile", access, Map.of()).path("code").asInt() == 0);
        assertAnonymousPrivateRequestsAreRefused();
        assertEquals(0, send(HttpMethod.GET, "/web/categories", null, Map.of()).path("code").asInt());
        assertEquals("unchanged", users.findById(user.getUserId()).orElseThrow().getNickname());
    }

    private void assertAnonymousPrivateRequestsAreRefused() {
        assertEquals(401, send(HttpMethod.GET, "/web/user/profile", null, Map.of()).path("code").asInt());
        assertEquals(401, send(HttpMethod.GET, "/web/user/articles", null, Map.of()).path("code").asInt());
        assertEquals(401, send(HttpMethod.PUT, "/web/user/profile", null,
                Map.of("nickname", "changed-by-nobody", "avatar", "")).path("code").asInt());
    }

    private JsonNode send(HttpMethod method, String path, @Nullable String token, Map<String, ?> body) {
        RestClient.RequestBodySpec spec = restClient().method(method).uri(path).contentType(MediaType.APPLICATION_JSON)
                .header("X-Forwarded-For", "198.51.100." + (CLIENT_IP.incrementAndGet() % 250 + 1));
        if (token != null) {
            spec.header("Authorization", "Bearer " + token);
        }
        return spec.body(body).exchange((request, response) -> JSON.readTree(new String(response.getBody()
                .readAllBytes(), StandardCharsets.UTF_8)));
    }
}
