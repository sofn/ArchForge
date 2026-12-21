package com.lesofn.archforge.cli.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.Test;

class VerifyCommandTest {

    private static final String FAILING_OUTPUT = """
            > Task :archforge-common:archforge-common-jpa:jar

            > Task :archforge-starters:archforge-trace-starter:jacocoTestCoverageVerification FAILED
            [ant:jacocoReport] Rule violated for bundle archforge-trace-starter: lines covered ratio is 0.78, but expected minimum is 0.92

            > Task :archforge-server-admin:test

            AdminApiIntegrationTest > 1.1 登录成功并获取token FAILED
                java.lang.IllegalStateException at DefaultCacheAwareContextLoaderDelegate.java:195

            222 tests completed, 1 failed, 58 skipped

            > Task :archforge-server-admin:test FAILED

            BUILD FAILED in 1m 39s
            """;

    @Test
    void dockerLessAddsTheSlowExclusionAndAlwaysContinues() {
        assertEquals(List.of("./gradlew", "verify", "--continue", "--console=plain"), VerifyCommand.gradleCommand(false));
        assertEquals(List.of("./gradlew", "verify", "--continue", "--console=plain", "-PexcludeTags=slow"),
                VerifyCommand.gradleCommand(true));
    }

    @Test
    void aFailingBuildNamesTheFailedTasksTestsAndCoverageRules() {
        VerifyCommand.Summary summary = VerifyCommand.summarize(1, FAILING_OUTPUT);

        assertFalse(summary.passed());
        assertEquals(List.of(":archforge-starters:archforge-trace-starter:jacocoTestCoverageVerification",
                ":archforge-server-admin:test"), summary.failedTasks());
        assertEquals(List.of("AdminApiIntegrationTest > 1.1 登录成功并获取token"), summary.failedTests());
        assertEquals(List.of("archforge-trace-starter: lines covered ratio is 0.78, but expected minimum is 0.92"),
                summary.coverageViolations());
    }

    @Test
    void theExitCodeDecidesNotTheOutput() {
        assertTrue(VerifyCommand.summarize(0, "BUILD SUCCESSFUL in 3m 36s").passed());
        // a non-zero exit without a recognisable failure line (daemon crash, configuration error) is still a FAIL
        VerifyCommand.Summary crashed = VerifyCommand.summarize(1, "FAILURE: Build failed with an exception.");
        assertFalse(crashed.passed());
        assertEquals(List.of(), crashed.failedTasks());
    }

    @Test
    void theJsonFormCarriesEveryFieldAnAgentNeeds() {
        Map<String, Object> json = VerifyCommand.summarize(1, FAILING_OUTPUT).toMap(Path.of("build/verify.log"), true);

        assertEquals("FAIL", json.get("result"));
        assertEquals(true, json.get("dockerLess"));
        assertEquals(2, ((List<?>) Objects.requireNonNull(json.get("failedTasks"))).size());
        assertEquals("build/verify.log", json.get("log"));
        assertEquals(List.of("result", "dockerLess", "failedTasks", "failedTests", "coverageViolations", "log"),
                List.copyOf(json.keySet()));
    }

    @Test
    void theTextFormIsABannerWithOneLinePerFailure() {
        String text = VerifyCommand.summarize(1, FAILING_OUTPUT).render(Path.of("build/verify.log"), true);

        assertTrue(text.contains("Result: FAIL"));
        assertTrue(text.contains("[FAIL] task :archforge-server-admin:test"));
        assertTrue(text.contains("[FAIL] test AdminApiIntegrationTest > 1.1 登录成功并获取token"));
        assertTrue(text.contains("[FAIL] coverage archforge-trace-starter:"));
        assertTrue(text.contains("build/verify.log"));
    }
}
