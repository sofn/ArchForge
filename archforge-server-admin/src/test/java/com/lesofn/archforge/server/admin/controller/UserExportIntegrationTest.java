package com.lesofn.archforge.server.admin.controller;

import static org.junit.jupiter.api.Assertions.*;

import tools.jackson.databind.ObjectMapper;
import org.jspecify.annotations.Nullable;
import com.lesofn.archforge.common.persistence.testsupport.AbstractIntegrationTest;
import com.lesofn.archforge.server.admin.Application;
import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.Map;
import org.dhatim.fastexcel.reader.ReadableWorkbook;
import org.dhatim.fastexcel.reader.Row;
import org.dhatim.fastexcel.reader.Sheet;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.web.client.RestClient;

/**
 * Integration test for {@code GET /user/export}: verifies the endpoint produces a valid xlsx stream
 * readable by FastExcel.
 *
 * @author sofn
 */
@SpringBootTest(
        classes = Application.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@Tag("slow")
class UserExportIntegrationTest extends AbstractIntegrationTest {
    private static final String FIXTURE_PASSWORD = "Fixture-7!" + java.util.UUID.randomUUID();
    @org.springframework.beans.factory.annotation.Autowired
    private com.lesofn.archforge.user.api.service.SysUserService fixtureUsers;
    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.security.crypto.password.PasswordEncoder fixtureEncoder;

    @LocalServerPort
    int port;

    private RestClient restClient;
    private @Nullable String accessToken;
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @BeforeAll
    @SuppressWarnings("unchecked")
    void setup() {
        fixtureUsers.updatePassword(1L, fixtureEncoder.encode(FIXTURE_PASSWORD));
        restClient = RestClient.builder().baseUrl("http://localhost:" + port).build();
        String resp = restClient
                .post()
                .uri("/admin/auth/login")
                .header("Content-Type", "application/json")
                .body(Map.of("username", "admin", "password", FIXTURE_PASSWORD))
                .retrieve()
                .body(String.class);
        try {
            Map<String, Object> body = MAPPER.readValue(resp, Map.class);
            Map<String, Object> data = dataOf(body);
            accessToken = (String) data.get("accessToken");
        } catch (Exception e) {
            throw new RuntimeException("login failed: " + resp, e);
        }
        assertNotNull(accessToken, "accessToken must be present after login");
    }

    @Test
    void exportReturnsXlsxWithUserRows() throws Exception {
        byte[] bytes = restClient
                .get()
                .uri("/admin/user/export")
                .header("Authorization", "Bearer " + accessToken)
                .retrieve()
                .body(byte[].class);

        assertNotNull(bytes);
        assertTrue(bytes.length > 0, "xlsx bytes should not be empty");

        try (ReadableWorkbook wb = new ReadableWorkbook(new ByteArrayInputStream(bytes))) {
            Sheet sheet = wb.getFirstSheet();
            assertNotNull(sheet, "first sheet must exist");
            try (java.util.stream.Stream<Row> stream = sheet.openStream()) {
                List<Row> rows = stream.toList();
                assertTrue(rows.size() >= 2, "header + at least one user row, got " + rows.size());
                Row header = rows.getFirst();
                assertEquals("ID", header.getCellAsString(0).orElse(""));
                assertEquals("Username", header.getCellAsString(1).orElse(""));
            }
        }
    }
}
