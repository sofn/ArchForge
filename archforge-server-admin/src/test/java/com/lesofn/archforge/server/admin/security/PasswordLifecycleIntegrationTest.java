package com.lesofn.archforge.server.admin.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lesofn.archforge.infrastructure.auth.stp.StpAdminUtil;
import com.lesofn.archforge.user.api.domain.SysUser;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

class PasswordLifecycleIntegrationTest extends AbstractAccountSecurityIntegrationTest {
    @ParameterizedTest
    @ValueSource(strings = {
            "new", "reset", "expired"
    })
    void directRequestsAndRefreshRemainRestrictedUntilVerifiedOwnPasswordChange(String condition) {
        SysUser user = account(condition.equals("new"));
        if (condition.equals("reset")) {
            users.resetPassword(user.getUserId(), encoder.encode(OLD_PASSWORD));
        } else if (condition.equals("expired")) {
            user.setPasswordChangedAt(LocalDateTime.now(ZoneOffset.UTC).minusDays(2));
            users.update(user);
        }
        JsonNode loggedIn = login(user, OLD_PASSWORD);
        assertEquals(0, loggedIn.path("code").asInt(), loggedIn.toString());
        JsonNode data = loggedIn.path("data");
        assertTrue(data.path("passwordChangeRequired").asBoolean());
        String access = data.path("accessToken").asString();
        String refresh = data.path("refreshToken").asString();
        assertEquals(10135, post("/admin/user", access, Map.of("currentPage", 1, "pageSize", 5)).path("code").asInt());
        JsonNode identity = get("/admin/auth/getLoginUserInfo", access);
        assertEquals(0, identity.path("code").asInt(), identity.toString());
        assertTrue(identity.path("data").path("passwordChangeRequired").asBoolean());
        assertEquals(10135, get("/admin/auth/getRouters", access).path("code").asInt());
        String securityStamp = java.util.Objects.requireNonNull(redis.opsForValue().get(
                com.lesofn.archforge.infrastructure.auth.service.UserSessionRevoker.ADMIN_REFRESH_SECURITY_KEY_PREFIX +
                        refresh));
        assertEquals(10135, post("/admin/auth/refresh-token", null, Map.of("refreshToken", refresh)).path("code").asInt());
        assertEquals(String.valueOf(user.getUserId()), redis.opsForValue().get(
                com.lesofn.archforge.infrastructure.auth.service.UserSessionRevoker.ADMIN_REFRESH_TOKEN_KEY_PREFIX + refresh));
        assertEquals(securityStamp, redis.opsForValue().get(
                com.lesofn.archforge.infrastructure.auth.service.UserSessionRevoker.ADMIN_REFRESH_SECURITY_KEY_PREFIX +
                        refresh));
        assertEquals(10135, post("/admin/auth/refresh-token", null, Map.of("refreshToken", refresh)).path("code").asInt());
        SysUser beforeUnchanged = users.findById(user.getUserId()).orElseThrow();
        JsonNode unchanged = post("/admin/user/change-password", access,
                Map.of("oldPassword", OLD_PASSWORD, "newPassword", OLD_PASSWORD, "confirmPassword", OLD_PASSWORD));
        assertEquals(10134, unchanged.path("code").asInt(), unchanged.toString());
        SysUser afterUnchanged = users.findById(user.getUserId()).orElseThrow();
        assertEquals(beforeUnchanged.getPassword(), afterUnchanged.getPassword());
        assertEquals(beforeUnchanged.getPasswordChangedAt(), afterUnchanged.getPasswordChangedAt());
        assertEquals(beforeUnchanged.isPasswordChangeRequired(), afterUnchanged.isPasswordChangeRequired());
        assertNotNull(StpAdminUtil.STP_LOGIC.getLoginIdByToken(access));
        assertEquals(10135, get("/admin/auth/getRouters", access).path("code").asInt());
        JsonNode changed = post("/admin/user/change-password", access,
                Map.of("oldPassword", OLD_PASSWORD, "newPassword", NEW_PASSWORD, "confirmPassword", NEW_PASSWORD));
        assertEquals(0, changed.path("code").asInt(), changed.toString());
        assertNull(StpAdminUtil.STP_LOGIC.getLoginIdByToken(access));
        assertNull(redis.opsForValue().get(
                com.lesofn.archforge.infrastructure.auth.service.UserSessionRevoker.ADMIN_REFRESH_TOKEN_KEY_PREFIX + refresh));
        assertNull(redis.opsForValue().get(
                com.lesofn.archforge.infrastructure.auth.service.UserSessionRevoker.ADMIN_REFRESH_SECURITY_KEY_PREFIX +
                        refresh));
        assertFalse(users.findById(user.getUserId()).orElseThrow().isPasswordChangeRequired());
        JsonNode personalLogin = login(user, NEW_PASSWORD);
        assertEquals(0, personalLogin.path("code").asInt(), personalLogin.toString());
        assertFalse(personalLogin.path("data").path("passwordChangeRequired").asBoolean());
        String personalAccess = personalLogin.path("data").path("accessToken").asString();
        assertEquals(0, post("/admin/user", personalAccess, Map.of("currentPage", 1, "pageSize", 5)).path("code").asInt());
        String personalRefresh = personalLogin.path("data").path("refreshToken").asString();
        assertEquals(0, post("/admin/auth/refresh-token", null, Map.of("refreshToken", personalRefresh)).path("code").asInt());
        assertEquals(10110, post("/admin/auth/refresh-token", null, Map.of("refreshToken", personalRefresh)).path("code")
                .asInt());
    }

    @Test
    void actualMigrationPreservesOrdinaryAccountsMarksHistoricalSeedAndRestrictsNewRows() throws Exception {
        String schema = "lifecycle_migration_" + java.util.UUID.randomUUID().toString().replace("-", "");
        String seed = new org.springframework.core.io.ClassPathResource("db/migration/__root/V2__init_seed_data.sql")
                .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        java.util.regex.Matcher hash = java.util.regex.Pattern.compile("'(\\$2a\\$[^']+)'").matcher(seed);
        assertTrue(hash.find(), "Historical seed must contain its encoded credential");
        try (java.sql.Connection connection = java.util.Objects.requireNonNull(jdbc.getDataSource()).getConnection();
                java.sql.Statement sql = connection.createStatement()) {
            sql.executeUpdate("CREATE SCHEMA " + schema);
            try {
                sql.executeUpdate("SET search_path TO " + schema);
                sql.executeUpdate(
                        "CREATE TABLE sys_user(user_id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY, password TEXT)");
                try (java.sql.PreparedStatement insert = connection.prepareStatement(
                        "INSERT INTO sys_user(password) VALUES (?)")) {
                    insert.setString(1, encoder.encode("Ordinary-Passw0rd"));
                    insert.executeUpdate();
                    insert.setString(1, hash.group(1));
                    insert.executeUpdate();
                }
                org.springframework.jdbc.datasource.init.ScriptUtils.executeSqlScript(connection,
                        new org.springframework.core.io.ClassPathResource("db/migration/__root/V31__password_lifecycle.sql"));
                try (java.sql.ResultSet migrated = sql.executeQuery(
                        "SELECT password_change_required,password_changed_at FROM sys_user ORDER BY user_id")) {
                    assertTrue(migrated.next());
                    assertFalse(migrated.getBoolean(1));
                    assertNotNull(migrated.getTimestamp(2));
                    assertTrue(migrated.next());
                    assertTrue(migrated.getBoolean(1));
                    assertNotNull(migrated.getTimestamp(2));
                    assertFalse(migrated.next());
                }
                sql.executeUpdate("INSERT INTO sys_user(password) VALUES ('encoded-new-account')");
                try (java.sql.ResultSet created = sql.executeQuery(
                        "SELECT password_change_required FROM sys_user WHERE user_id=3")) {
                    assertTrue(created.next());
                    assertTrue(created.getBoolean(1));
                }
            } finally {
                sql.executeUpdate("SET search_path TO public");
                sql.executeUpdate("DROP SCHEMA " + schema + " CASCADE");
            }
        }
    }

}
