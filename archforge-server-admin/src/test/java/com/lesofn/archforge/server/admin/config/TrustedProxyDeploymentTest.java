package com.lesofn.archforge.server.admin.config;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Every shipped shape puts a proxy in front of the applications. Without a trusted-proxy list each client has the
 * proxy's address: the per-IP login limit becomes one limit for the whole site and the audit log IPs are useless.
 */
class TrustedProxyDeploymentTest {

    private static final Path REPO = Path.of("..");

    @Test
    void everyProdLikeProfileAndComposeFileSetsTheTrustedProxies() throws IOException {
        for (String file : List.of(
                "archforge-server-admin/src/main/resources/application-prod.yaml",
                "archforge-server-admin/src/main/resources/application-staging.yaml",
                "archforge-server-web/src/main/resources/application-prod.yaml",
                "archforge-server-web/src/main/resources/application-staging.yaml",
                "docker/docker-compose.prod.yml",
                "docker/docker-compose.staging.yml",
                "docker/docker-compose.allinone.yml")) {
            assertTrue(Files.readString(REPO.resolve(file)).contains("TRUSTED_PROXIES"), file + " has no TRUSTED_PROXIES");
        }
    }
}
