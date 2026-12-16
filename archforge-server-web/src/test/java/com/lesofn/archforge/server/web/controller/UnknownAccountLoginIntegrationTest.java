package com.lesofn.archforge.server.web.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.lesofn.archforge.server.web.AbstractWebIntegrationTest;
import com.lesofn.archforge.user.api.domain.SysUser;
import com.lesofn.archforge.user.api.service.SysUserService;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;

/** The login must not tell an unknown account from a wrong password — neither by status nor by body. */
@Tag("slow")
class UnknownAccountLoginIntegrationTest extends AbstractWebIntegrationTest {

    @Autowired
    private SysUserService sysUserService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void unknownAccountAnswersLikeAWrongPassword() {
        SysUser known = new SysUser();
        known.setUsername("known.login.user");
        known.setNickname("known");
        known.setEmail("known.login.user@example.com");
        known.prepareForCreate(passwordEncoder.encode("Right-Passw0rd"));
        sysUserService.create(known);

        String wrongPassword = login("known.login.user", "Wrong-Passw0rd");
        assertEquals(wrongPassword, login("no.such.user", "Wrong-Passw0rd"));
        assertEquals(wrongPassword, login("no.such.user@example.com", "Wrong-Passw0rd"));
    }

    private String login(String username, String password) {
        return restClient().post().uri("/web/login").contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("username", username, "password", password))
                .exchange((request, response) -> response.getStatusCode().value() + " " + new String(response.getBody()
                        .readAllBytes(), StandardCharsets.UTF_8));
    }
}
