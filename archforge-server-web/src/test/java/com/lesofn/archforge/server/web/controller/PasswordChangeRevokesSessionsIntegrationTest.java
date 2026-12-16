package com.lesofn.archforge.server.web.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lesofn.archforge.server.web.AbstractWebIntegrationTest;
import com.lesofn.archforge.user.api.domain.SysUser;
import com.lesofn.archforge.user.api.service.SysUserService;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Whoever stole a session must lose it when the owner changes the password — access token and refresh token. */
@Tag("slow")
class PasswordChangeRevokesSessionsIntegrationTest extends AbstractWebIntegrationTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Autowired
    private SysUserService sysUserService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void changingThePasswordEndsEverySessionAndNeedsAStrongPassword() throws Exception {
        SysUser user = new SysUser();
        user.setUsername("pw.change.user");
        user.setNickname("pw");
        user.setEmail("pw.change.user@example.com");
        user.prepareForCreate(passwordEncoder.encode("Old-Passw0rd"));
        sysUserService.create(user);

        JsonNode login = OBJECT_MAPPER.readTree(post("/web/login", null,
                Map.of("username", "pw.change.user", "password", "Old-Passw0rd")).body()).get("data");
        String accessToken = login.get("accessToken").asString();
        String refreshToken = login.get("refreshToken").asString();
        assertEquals(200, get("/web/user/profile", accessToken));

        // six characters used to be enough here, while registration asks for eight with mixed case and a digit
        assertFalse(post("/web/user/change-password", accessToken, Map.of("oldPassword", "Old-Passw0rd",
                "newPassword", "abcdefgh", "confirmPassword", "abcdefgh")).body().contains("\"data\":true"));

        assertTrue(post("/web/user/change-password", accessToken, Map.of("oldPassword", "Old-Passw0rd",
                "newPassword", "New-Passw0rd", "confirmPassword", "New-Passw0rd")).body().contains("\"data\":true"));

        assertEquals(401, get("/web/user/profile", accessToken));
        assertFalse(post("/web/refresh-token", null, Map.of("refreshToken", refreshToken)).body()
                .contains("accessToken"));
    }

    private record Answer(int status, String body) {
    }

    private Answer post(String path, @Nullable String token, Map<String, String> body) {
        RestClient.RequestBodySpec spec = restClient().post().uri(path).contentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            spec.header("Authorization", "Bearer " + token);
        }
        return spec.body(body).exchange((request, response) -> new Answer(response.getStatusCode().value(), new String(response
                .getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }

    private int get(String path, String token) {
        return restClient().get().uri(path).header("Authorization", "Bearer " + token)
                .exchange((request, response) -> response.getStatusCode().value());
    }
}
