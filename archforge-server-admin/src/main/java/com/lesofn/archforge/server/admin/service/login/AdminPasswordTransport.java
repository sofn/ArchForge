package com.lesofn.archforge.server.admin.service.login;

import com.lesofn.archforge.common.encrypt.RsaEncrypter;
import com.lesofn.archforge.infrastructure.auth.errors.AdminAuthErrorCode;
import com.lesofn.archforge.infrastructure.auth.errors.AdminAuthException;
import com.lesofn.archforge.infrastructure.config.ArchForgeProperties;
import java.util.Objects;
import org.springframework.core.env.Environment;

/** The same RSA-OAEP transport applies to login and account-security reauthentication. */
public final class AdminPasswordTransport {
    private AdminPasswordTransport() {
    }

    public static String decrypt(String input, ArchForgeProperties properties, Environment environment) {
        try {
            return RsaEncrypter.decrypt(input, Objects.requireNonNull(properties.getRsaPrivateKey()));
        } catch (Exception invalid) {
            if (environment.matchesProfiles("prod") || environment.matchesProfiles("staging")) {
                throw new AdminAuthException(AdminAuthErrorCode.USERNAME_PASSWORD_ERROR);
            }
            return input;
        }
    }
}
