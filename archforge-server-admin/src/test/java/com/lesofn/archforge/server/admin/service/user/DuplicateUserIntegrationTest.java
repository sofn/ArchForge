package com.lesofn.archforge.server.admin.service.user;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lesofn.archforge.common.persistence.testsupport.AbstractIntegrationTest;
import com.lesofn.archforge.server.admin.Application;
import com.lesofn.archforge.user.api.domain.SysUser;
import com.lesofn.archforge.user.api.errors.AdminUserErrorCode;
import com.lesofn.archforge.user.api.errors.AdminUserException;
import com.lesofn.archforge.user.api.service.SysUserService;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.sql.Statement;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * A login name identifies one account. Two rows with one name make the single-result finder throw, and then neither
 * account can log in — so the second one must be refused, by the service and by the database.
 */
@SpringBootTest(classes = Application.class)
class DuplicateUserIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private SysUserService sysUserService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void aSecondUserWithTheSameNameIsRefused() {
        sysUserService.create(user("dup.user", "dup.user@example.com"));

        AdminUserException sameName = assertThrows(AdminUserException.class,
                () -> sysUserService.create(user("dup.user", "other@example.com")));
        assertEquals(AdminUserErrorCode.ACCOUNT_EXISTS.getCode(), sameName.getErrorInfo().getCode());
        assertThrows(AdminUserException.class, () -> sysUserService.create(user("dup.user2", "dup.user@example.com")));
        assertEquals(1, count("username = 'dup.user'"));
        assertEquals(1, count("email = 'dup.user@example.com'"));
    }

    @Test
    void renamingToATakenNameIsRefused() {
        sysUserService.create(user("taken.name", "taken.name@example.com"));
        SysUser other = sysUserService.create(user("free.name", "free.name@example.com"));

        assertThrows(AdminUserException.class,
                () -> sysUserService.updateProfile(other.getUserId(), "taken.name", null, null, null, null, null, null));
        assertEquals(1, count("username = 'taken.name'"));
    }

    @Test
    void theDatabaseRefusesADuplicateOnItsOwn() {
        sysUserService.create(user("db.level", "db.level@example.com"));

        assertThrows(DuplicateKeyException.class, () -> jdbcTemplate.update(
                "INSERT INTO sys_user (username, nickname, email, password, status, is_admin, deleted) " +
                        "VALUES ('db.level', 'x', '', 'x', 1, 0, 0)"));
    }

    /** V29 must stop on a database that already holds duplicates — and say which — instead of picking a winner. */
    @Test
    void theMigrationStopsOnExistingDuplicates() throws Exception {
        String v29 = new ClassPathResource("db/migration/__root/V29__sys_user_unique_username_email.sql")
                .getContentAsString(StandardCharsets.UTF_8);

        String message = jdbcTemplate.execute((ConnectionCallback<String>) connection -> {
            connection.setAutoCommit(false);
            try (Statement statement = connection.createStatement()) {
                // a session-local sys_user shadows the real one for this transaction only
                statement.execute("CREATE TEMP TABLE sys_user (username text, email text) ON COMMIT DROP");
                statement.execute("INSERT INTO sys_user VALUES ('twice', ''), ('twice', '')");
                statement.execute(v29);
                return "no error";
            } catch (SQLException e) {
                return String.valueOf(e.getMessage());
            } finally {
                connection.rollback();
                connection.setAutoCommit(true);
            }
        });

        assertTrue(String.valueOf(message).contains("duplicate usernames: twice"), String.valueOf(message));
    }

    private int count(String where) {
        Integer rows = jdbcTemplate.queryForObject("SELECT count(*) FROM sys_user WHERE " + where, Integer.class);
        return rows == null ? 0 : rows;
    }

    private static SysUser user(String username, String email) {
        SysUser user = new SysUser();
        user.setUsername(username);
        user.setNickname(username);
        user.setEmail(email);
        user.prepareForCreate("encoded-password");
        return user;
    }
}
