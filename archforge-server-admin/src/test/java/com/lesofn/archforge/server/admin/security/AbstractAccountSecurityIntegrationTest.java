package com.lesofn.archforge.server.admin.security;

import com.lesofn.archforge.common.persistence.testsupport.AbstractIntegrationTest;
import com.lesofn.archforge.server.admin.Application;
import com.lesofn.archforge.server.admin.service.user.TotpService;
import com.lesofn.archforge.user.api.domain.SysUser;
import com.lesofn.archforge.user.api.service.SysUserService;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(classes = Application.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "arch-forge.captcha.enabled=false", "arch-forge.scheduler.enabled=false",
                "arch-forge.totp.enabled=true", "arch-forge.login.password-expiry-days=1",
                "arch-forge.security.trusted-proxies=127.0.0.1,::1"
        })
abstract class AbstractAccountSecurityIntegrationTest extends AbstractIntegrationTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final AtomicInteger CLIENT_IP = new AtomicInteger();
    protected static final String OLD_PASSWORD = "Old-7!" + UUID.randomUUID();
    protected static final String NEW_PASSWORD = "New-7!" + UUID.randomUUID();
    @LocalServerPort
    private int port;
    @Autowired
    protected SysUserService users;
    @Autowired
    protected PasswordEncoder encoder;
    @Autowired
    protected StringRedisTemplate redis;
    @Autowired
    protected TotpService totp;
    @Autowired
    protected JdbcTemplate jdbc;

    @DynamicPropertySource
    static void configureTestMasterKey(DynamicPropertyRegistry registry) {
        registry.add("arch-forge.totp.master-key", () -> Base64.getEncoder().encodeToString(new byte[32]));
    }

    protected SysUser account(boolean requiresChange) {
        SysUser user = new SysUser();
        user.setUsername("security." + UUID.randomUUID().toString().substring(0, 8));
        user.setNickname("Account security fixture");
        user.setIsAdmin(true);
        user.prepareForCreate(encoder.encode(OLD_PASSWORD));
        if (!requiresChange) {
            user.changePassword(java.util.Objects.requireNonNull(user.getPassword()));
        }
        return users.create(user);
    }

    protected JsonNode login(SysUser user, String password) {
        return post("/admin/auth/login", null, Map.of("username", user.getUsername(), "password", password));
    }

    protected JsonNode post(String path, @Nullable String token, Map<String, ?> body) {
        return request(HttpMethod.POST, path, token, body);
    }

    protected JsonNode get(String path, @Nullable String token) {
        return request(HttpMethod.GET, path, token, Map.of());
    }

    private JsonNode request(HttpMethod method, String path, @Nullable String token, Map<String, ?> body) {
        RestClient.RequestBodySpec spec = RestClient.builder().baseUrl("http://localhost:" + port).build().method(method)
                .uri(path).contentType(MediaType.APPLICATION_JSON)
                .header("X-Forwarded-For", "198.51.100." + (CLIENT_IP.incrementAndGet() % 250 + 1));
        if (token != null) {
            spec.header("Authorization", "Bearer " + token);
        }
        return spec.body(body).exchange((request, response) -> JSON.readTree(new String(response.getBody()
                .readAllBytes(), StandardCharsets.UTF_8)));
    }
}
