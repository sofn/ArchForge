package com.lesofn.archforge.server.web.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.lesofn.archforge.infrastructure.file.FileStorageService;
import com.lesofn.archforge.server.web.AbstractWebIntegrationTest;
import com.lesofn.archforge.user.api.domain.SysFile;
import com.lesofn.archforge.user.api.domain.SysUser;
import com.lesofn.archforge.user.api.service.SysFileService;
import com.lesofn.archforge.user.api.service.SysUserService;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Verifies {@code GET /web/file/{fileId}} end-to-end through {@code WebAuthInterceptor}: public files download
 * anonymously, while private files download for the uploader (200) and return 404 to anonymous callers and other users.
 */
@Tag("slow")
class WebFileDownloadIntegrationTest extends AbstractWebIntegrationTest {

    @Autowired
    private SysUserService sysUserService;

    @Autowired
    private SysFileService sysFileService;

    @Autowired
    private FileStorageService fileStorageService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void privateFileDownloadsForUploaderOnlyWhilePublicDownloadsAnonymously() throws Exception {
        SysUser owner = createUser("file.owner.t3", "file.owner.t3@example.com");
        SysUser other = createUser("file.other.t3", "file.other.t3@example.com");

        byte[] content = "hello-file".getBytes(StandardCharsets.UTF_8);
        String publicPath = "test/t3-public.txt";
        String privatePath = "test/t3-private.txt";
        fileStorageService.upload(publicPath, new ByteArrayInputStream(content), MediaType.TEXT_PLAIN_VALUE, content.length);
        fileStorageService.upload(privatePath, new ByteArrayInputStream(content), MediaType.TEXT_PLAIN_VALUE, content.length);

        SysFile publicFile = createFileRecord(publicPath, owner.getUserId(), true);
        SysFile privateFile = createFileRecord(privatePath, owner.getUserId(), false);

        String ownerToken = login("file.owner.t3", "Passw0rd123");
        String otherToken = login("file.other.t3", "Passw0rd123");

        assertEquals(200, downloadStatus(publicFile.getFileId(), null));
        assertEquals(404, downloadStatus(privateFile.getFileId(), null));
        assertEquals(404, downloadStatus(privateFile.getFileId(), otherToken));
        assertEquals(200, downloadStatus(privateFile.getFileId(), ownerToken));
    }

    private SysUser createUser(String username, String email) {
        SysUser user = new SysUser();
        user.setUsername(username);
        user.setNickname(username);
        user.setEmail(email);
        user.prepareForCreate(passwordEncoder.encode("Passw0rd123"));
        return sysUserService.create(user);
    }

    private SysFile createFileRecord(String storagePath, Long creatorId, boolean publicVisible) {
        SysFile file = new SysFile();
        file.setOriginalName("note.txt");
        file.setStorageName(storagePath.substring(storagePath.lastIndexOf('/') + 1));
        file.setStoragePath(storagePath);
        file.setFileSize(10L);
        file.setContentType(MediaType.TEXT_PLAIN_VALUE);
        file.setExtension("txt");
        file.setStorageType("local");
        file.setCreatorId(creatorId);
        file.setPublicVisible(publicVisible);
        return sysFileService.create(file);
    }

    private String login(String username, String password) throws Exception {
        String body = restClient().post().uri("/web/login").contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("username", username, "password", password))
                .retrieve()
                .body(String.class);
        JsonNode root = objectMapper.readTree(Objects.requireNonNull(body));
        JsonNode data = root.has("data") ? root.get("data") : root;
        String token = data.get("accessToken").asString();
        assertNotNull(token);
        return token;
    }

    private int downloadStatus(Long fileId, @Nullable String token) {
        org.springframework.web.client.RestClient.RequestHeadersSpec<?> spec = restClient()
                .get()
                .uri("/web/file/" + fileId);
        if (token != null) {
            spec = spec.header("Authorization", "Bearer " + token);
        }
        return spec.exchange((request, response) -> response.getStatusCode().value());
    }
}
