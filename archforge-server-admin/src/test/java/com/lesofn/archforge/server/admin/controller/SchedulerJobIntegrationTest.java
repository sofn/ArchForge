package com.lesofn.archforge.server.admin.controller;

import static org.junit.jupiter.api.Assertions.*;

import tools.jackson.databind.ObjectMapper;
import org.jspecify.annotations.Nullable;
import com.lesofn.archforge.common.persistence.testsupport.AbstractIntegrationTest;
import com.lesofn.archforge.server.admin.Application;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.web.client.RestClient;

/**
 * RestClient-based integration test for {@code /admin/scheduler-job/*} endpoints. Walks the full lifecycle:
 * login → add → list → run → log → pause → resume → delete.
 *
 * @author sofn
 */
@SpringBootTest(
        classes = Application.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@Tag("slow")
class SchedulerJobIntegrationTest extends AbstractIntegrationTest {
    private static final String FIXTURE_PASSWORD = "Fixture-7!" + java.util.UUID.randomUUID();
    @org.springframework.beans.factory.annotation.Autowired
    private com.lesofn.archforge.user.api.service.SysUserService fixtureUsers;
    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.security.crypto.password.PasswordEncoder fixtureEncoder;

    @LocalServerPort
    int port;

    private RestClient rest;
    private @Nullable String accessToken;
    private static final ObjectMapper M = new ObjectMapper();
    private @Nullable Long createdJobId;

    @BeforeAll
    @SuppressWarnings("unchecked")
    void setup() throws Exception {
        fixtureUsers.updatePassword(1L, fixtureEncoder.encode(FIXTURE_PASSWORD));
        rest = RestClient.builder().baseUrl("http://localhost:" + port).build();
        String resp = rest.post()
                .uri("/admin/auth/login")
                .header("Content-Type", "application/json")
                .body(Map.of("username", "admin", "password", FIXTURE_PASSWORD))
                .retrieve()
                .body(String.class);
        Map<String, Object> body = M.readValue(resp, Map.class);
        Map<String, Object> data = dataOf(body);
        accessToken = (String) java.util.Objects.requireNonNull(data.get("accessToken"));
        assertNotNull(accessToken);
    }

    private Map<String, Object> get(String path, @Nullable Map<String, Object> params) {
        try {
            StringBuilder uri = new StringBuilder(path);
            if (params != null && !params.isEmpty()) {
                uri.append("?");
                boolean first = true;
                for (Map.Entry<String, Object> entry : params.entrySet()) {
                    if (!first) {
                        uri.append("&");
                    }
                    first = false;
                    uri.append(entry.getKey()).append("=").append(entry.getValue());
                }
            }
            String resp = rest.get()
                    .uri(uri.toString())
                    .header("Authorization", "Bearer " + accessToken)
                    .retrieve()
                    .body(String.class);
            return M.readValue(resp, Map.class);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private Map<String, Object> post(String path, @Nullable Object body) {
        try {
            String resp = rest.post()
                    .uri(path)
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + accessToken)
                    .body(body == null ? "" : M.writeValueAsString(body))
                    .retrieve()
                    .body(String.class);
            return M.readValue(resp, Map.class);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private Map<String, Object> put(String path, Object body) {
        try {
            String resp = rest.put()
                    .uri(path)
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + accessToken)
                    .body(body == null ? "" : M.writeValueAsString(body))
                    .retrieve()
                    .body(String.class);
            return M.readValue(resp, Map.class);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private Map<String, Object> delete(String path) {
        try {
            String resp = rest.delete()
                    .uri(path)
                    .header("Authorization", "Bearer " + accessToken)
                    .retrieve()
                    .body(String.class);
            return M.readValue(resp, Map.class);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    @Order(1)
    void validateCron() {
        Map<String, Object> good = post("/admin/scheduler-job/validate-cron", Map.of("cron", "0/30 * * * * ?"));
        assertEquals(0, good.get("code"));
        assertEquals(true, good.get("data"));

        Map<String, Object> bad = post("/admin/scheduler-job/validate-cron", Map.of("cron", "not-a-cron"));
        assertEquals(0, bad.get("code"));
        assertEquals(false, bad.get("data"));
    }

    @Test
    @Order(2)
    @SuppressWarnings("unchecked")
    void addJob() {
        Map<String, Object> resp = post(
                "/admin/scheduler-job/add",
                Map.of(
                        "jobName", "it-demo-hello",
                        "jobGroup", "DEFAULT",
                        "description", "integration test demo job",
                        "beanName", "demoSchedulerJob",
                        "methodName", "echo",
                        "methodParams", "[\"hello-from-it\"]",
                        "cron", "0 0 1 1 1 *",
                        "misfirePolicy", 1,
                        "concurrent", false));
        assertEquals(0, resp.get("code"), "add failed: " + resp);
        createdJobId = numOf(resp, "data");
        assertNotNull(createdJobId);
    }

    @Test
    @Order(3)
    @SuppressWarnings("unchecked")
    void listJobs() {
        Map<String, Object> resp = get(
                "/admin/scheduler-job",
                Map.of("jobName", "it-demo", "currentPage", 1, "pageSize", 10));
        assertEquals(0, resp.get("code"));
        Map<String, Object> data = dataOf(resp);
        List<Map<String, Object>> list = listOf(data);
        assertTrue(
                list.stream().anyMatch(j -> "it-demo-hello".equals(j.get("jobName"))),
                "created job must appear in list");
    }

    @Test
    @Order(4)
    void runJobAndCheckLog() throws Exception {
        Map<String, Object> runResp = post("/admin/scheduler-job/run/" + createdJobId, null);
        assertEquals(0, runResp.get("code"), "run failed: " + runResp);

        // poll the log endpoint up to 5 seconds
        long deadline = System.currentTimeMillis() + 5_000;
        boolean found = false;
        while (System.currentTimeMillis() < deadline) {
            @SuppressWarnings("unchecked")
            Map<String, Object> logResp = get(
                    "/admin/scheduler-job/log",
                    Map.of("jobId", createdJobId, "currentPage", 1, "pageSize", 10));
            assertEquals(0, logResp.get("code"));
            @SuppressWarnings("unchecked")
            Map<String, Object> data = dataOf(logResp);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> list = listOf(data);
            if (!list.isEmpty()) {
                Map<String, Object> entry = list.getFirst();
                assertEquals(0, ((Number) java.util.Objects.requireNonNull(entry.get("status"))).intValue(),
                        "should be SUCCESS");
                found = true;
                break;
            }
            Thread.sleep(200);
        }
        assertTrue(found, "log row must be persisted within 5 seconds");
    }

    @Test
    @Order(5)
    void updateJob() {
        Map<String, Object> resp = put(
                "/admin/scheduler-job/update/" + createdJobId,
                Map.of(
                        "jobName", "it-demo-hello",
                        "jobGroup", "DEFAULT",
                        "description", "updated description",
                        "beanName", "demoSchedulerJob",
                        "methodName", "echo",
                        "methodParams", "[\"updated\"]",
                        "cron", "0 0 2 1 1 *",
                        "misfirePolicy", 1,
                        "concurrent", false));
        assertEquals(0, resp.get("code"));
    }

    @Test
    @Order(6)
    void pauseAndResume() {
        assertEquals(0, post("/admin/scheduler-job/pause/" + createdJobId, null).get("code"));
        assertEquals(0, post("/admin/scheduler-job/resume/" + createdJobId, null).get("code"));
    }

    @Test
    @Order(7)
    void deleteJob() {
        Map<String, Object> resp = delete("/admin/scheduler-job/" + createdJobId);
        assertEquals(0, resp.get("code"));
    }
}
