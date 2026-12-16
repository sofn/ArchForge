package com.lesofn.archforge.server.admin.config;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The code takes "now" in the system zone and stores it without one. A container runs in UTC unless told otherwise,
 * so the same build wrote times eight hours apart on a developer machine and in production, and the token expiry
 * sent to the browser was off by the same amount.
 */
class ContainerTimeZoneTest {

    private static final Path REPO = Path.of("..");

    @Test
    void everyBackendImageAndDeploymentSetsTheTimeZone() throws IOException {
        for (String file : List.of("docker/allinone/Dockerfile", "docker/fulljre/Dockerfile", "docker/jlink/Dockerfile",
                "docker/native/Dockerfile")) {
            assertTrue(Files.readString(REPO.resolve(file)).contains("\nENV TZ="), file + " has no ENV TZ");
        }
        for (String file : List.of("docker/docker-compose.prod.yml", "docker/docker-compose.staging.yml",
                "docker/docker-compose.allinone.yml")) {
            assertTrue(Files.readString(REPO.resolve(file)).contains("TZ: ${TZ:-"), file + " does not pass TZ");
        }
    }
}
