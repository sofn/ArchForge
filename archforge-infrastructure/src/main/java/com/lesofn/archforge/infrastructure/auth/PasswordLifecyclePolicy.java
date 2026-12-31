package com.lesofn.archforge.infrastructure.auth;

import com.lesofn.archforge.infrastructure.config.ArchForgeProperties;
import jakarta.annotation.PostConstruct;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/** Scalar password policy; user-domain reads belong to the application servers. */
@Service
@RequiredArgsConstructor
public class PasswordLifecyclePolicy {
    private final ArchForgeProperties properties;

    @PostConstruct
    void validateConfiguration() {
        if (properties.getLogin().getPasswordExpiryDays() < 0) {
            throw new IllegalStateException("arch-forge.login.password-expiry-days must be nonnegative");
        }
    }

    public boolean requiresChange(boolean required, @Nullable LocalDateTime changedAt) {
        return requiresChange(required, changedAt, LocalDateTime.now(ZoneOffset.UTC));
    }

    public boolean requiresChange(boolean required, @Nullable LocalDateTime changedAt, LocalDateTime now) {
        int days = properties.getLogin().getPasswordExpiryDays();
        return required || (days > 0 && (changedAt == null || !now.isBefore(changedAt.plusDays(days))));
    }
}
