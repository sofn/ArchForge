package com.lesofn.archforge.infrastructure.auth;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.lesofn.archforge.infrastructure.config.ArchForgeProperties;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("P0")
class PasswordLifecyclePolicyTest {
    @Test
    void expiryIsDisabledByDefaultButExplicitRestrictionAlwaysApplies() {
        PasswordLifecyclePolicy policy = new PasswordLifecyclePolicy(new ArchForgeProperties());
        assertFalse(policy.requiresChange(false, null));
        assertTrue(policy.requiresChange(true, null));
    }

    @Test
    void expiryStartsAtExactBoundaryAndUnknownAgeFailsClosedWhenEnabled() {
        ArchForgeProperties properties = new ArchForgeProperties();
        properties.getLogin().setPasswordExpiryDays(30);
        PasswordLifecyclePolicy policy = new PasswordLifecyclePolicy(properties);
        LocalDateTime changed = LocalDateTime.of(2026, 12, 1, 0, 0);
        assertFalse(policy.requiresChange(false, changed, changed.plusDays(30).minusNanos(1)));
        assertTrue(policy.requiresChange(false, changed, changed.plusDays(30)));
        assertTrue(policy.requiresChange(false, null, changed));
        properties.getLogin().setPasswordExpiryDays(-1);
        assertThrows(IllegalStateException.class, policy::validateConfiguration);
    }
}
