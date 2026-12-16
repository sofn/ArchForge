package com.lesofn.archforge.server.web.controller;

import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.lesofn.archforge.infrastructure.annotation.RateLimit;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.PostMapping;

/** Every public endpoint that sends a code, checks one or sets a password is rate limited (docs/specs/security.md). */
class WebAuthRateLimitCoverageTest {

    @Test
    void codeAndPasswordEndpointsAreRateLimited() {
        for (String path : List.of("/login", "/verification-code/send", "/register", "/forgot-password",
                "/reset-password")) {
            Method handler = Arrays.stream(WebAuthController.class.getDeclaredMethods())
                    .filter(m -> m.isAnnotationPresent(PostMapping.class))
                    .filter(m -> Arrays.asList(m.getAnnotation(PostMapping.class).value()).contains(path))
                    .findFirst()
                    .orElseThrow();
            assertNotNull(handler.getAnnotation(RateLimit.class), path + " has no @RateLimit");
        }
    }
}
