package com.lesofn.archforge.server.web.service;

import com.lesofn.archforge.infrastructure.config.ArchForgeProperties;
import com.lesofn.archforge.server.web.errors.WebAuthErrorCode;
import com.lesofn.archforge.server.web.errors.WebAuthException;
import com.lesofn.archforge.user.api.service.SysConfigService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Deployment policy is an upper bound; the admin parameter takes effect on every request. */
@Service
@RequiredArgsConstructor
public class RegistrationPolicy {
    private final ArchForgeProperties properties;
    private final SysConfigService configs;

    public boolean isEnabled() {
        return properties.getRegister().isEnabled() && configs.findByConfigKey("sys.account.registerUser")
                .map(config -> Boolean.parseBoolean(config.getConfigValue())).orElse(true);
    }

    public void requireEnabled() {
        if (!isEnabled()) {
            throw new WebAuthException(WebAuthErrorCode.REGISTER_DISABLED);
        }
    }
}
