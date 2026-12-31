package com.lesofn.archforge.user.internal.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lesofn.archforge.user.api.domain.SysUser;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("P0")
class PasswordLifecycleTest {
    @Test
    void newAndAdministratorResetPasswordsRequireChangeButSelfChangeClearsIt() {
        SysUser user = new SysUser();
        user.prepareForCreate("encoded-initial");
        assertTrue(user.isPasswordChangeRequired());
        assertNotNull(user.getPasswordChangedAt());
        user.changePassword("encoded-personal");
        assertFalse(user.isPasswordChangeRequired());
        user.resetPassword("encoded-reset");
        assertTrue(user.isPasswordChangeRequired());
        user.changePassword("encoded-personal-again");
        assertFalse(user.isPasswordChangeRequired());
    }
}
