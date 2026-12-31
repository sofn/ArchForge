package com.lesofn.archforge.server.web.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lesofn.archforge.server.web.AbstractWebIntegrationTest;
import com.lesofn.archforge.user.api.domain.SysUser;
import com.lesofn.archforge.user.api.service.SysUserService;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

class WebUserProfileIntegrationTest extends AbstractWebIntegrationTest {
    @Autowired
    private SysUserService users;
    @Autowired
    private PasswordEncoder encoder;
    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void savesOnlyTheAuthenticatedUsersNicknameAndAvatar() throws Exception {
        String username = "profile." + UUID.randomUUID().toString().substring(0, 8);
        SysUser user = new SysUser();
        user.setUsername(username);
        user.setNickname("Before");
        user.setEmail(username + "@example.com");
        user.prepareForCreate(encoder.encode("Old-Passw0rd"));
        users.create(user);
        String password = user.getPassword();
        JsonNode login = JSON.readTree(restClient().post().uri("/web/login").contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("username", username, "password", "Old-Passw0rd")).retrieve().body(String.class));
        String token = login.path("data").path("accessToken").asString();
        String result = restClient().put().uri("/web/user/profile").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).body(Map.of("nickname", "After", "avatar", "/avatar.png"))
                .retrieve().body(String.class);
        assertTrue(JSON.readTree(result).path("data").asBoolean());
        SysUser saved = users.findById(user.getUserId()).orElseThrow();
        assertEquals("After", saved.getNickname());
        assertEquals("/avatar.png", saved.getAvatar());
        assertEquals(password, saved.getPassword());
        assertEquals(user.getEmail(), saved.getEmail());
        assertEquals(user.getStatus(), saved.getStatus());
        JsonNode profile = JSON.readTree(restClient().get().uri("/web/user/profile")
                .header("Authorization", "Bearer " + token).retrieve().body(String.class)).path("data");
        assertEquals("After", profile.path("nickname").asString());
        assertEquals("/avatar.png", profile.path("avatar").asString());
    }
}
