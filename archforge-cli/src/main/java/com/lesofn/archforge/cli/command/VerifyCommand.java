package com.lesofn.archforge.cli.command;

import com.lesofn.archforge.cli.config.ProjectPaths;
import com.lesofn.archforge.cli.proc.ProcessRunner;
import com.lesofn.archforge.common.utils.jackson.JsonUtil;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

/**
 * {@code archforge verify}: runs every gate through {@code ./gradlew verify --continue} and reduces Gradle's output
 * to what failed. The exit code is Gradle's; the full output is kept in {@code build/verify.log}.
 */
@Command(
        mixinStandardHelpOptions = true,
        name = "verify",
        description = "Run every gate (./gradlew verify) and print a normalized PASS/FAIL summary")
public class VerifyCommand implements Callable<Integer> {

    private static final Pattern FAILED_TASK = Pattern.compile("^> Task (\\S+) FAILED$", Pattern.MULTILINE);
    private static final Pattern COVERAGE = Pattern.compile("Rule violated for bundle (.+)$", Pattern.MULTILINE);

    @Option(names = "--docker-less",
            description = "Skip the container-backed tests and the coverage floors (-PexcludeTags=slow)")
    boolean dockerLess;

    @Option(names = "--json", description = "Print the summary as one JSON object on the last line of stdout")
    boolean json;

    @Override
    public Integer call() {
        Path root = ProjectPaths.repoRoot();
        ProcessRunner.RunResult result = new ProcessRunner().runCapture(gradleCommand(dockerLess), root, true);
        Path log = root.resolve("build").resolve("verify.log");
        try {
            Files.createDirectories(Objects.requireNonNull(log.getParent()));
            Files.writeString(log, result.stdout(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        Summary summary = summarize(result.exitCode(), result.stdout());
        if (json) {
            System.out.println(JsonUtil.getObjectMapper().writeValueAsString(summary.toMap(log, dockerLess)));
        } else {
            System.out.println(summary.render(log, dockerLess));
        }
        return result.exitCode();
    }

    static List<String> gradleCommand(boolean dockerLess) {
        List<String> command = new ArrayList<>(List.of("./gradlew", "verify", "--continue", "--console=plain"));
        if (dockerLess) {
            command.add("-PexcludeTags=slow");
        }
        return command;
    }

    static Summary summarize(int exitCode, String gradleOutput) {
        return new Summary(exitCode == 0, groups(FAILED_TASK, gradleOutput), failedTests(gradleOutput), groups(COVERAGE,
                gradleOutput));
    }

    private static List<String> failedTests(String text) {
        List<String> found = new ArrayList<>();
        for (String line : text.lines().toList()) {
            if (line.startsWith("> Task ") || !line.endsWith(" FAILED")) {
                continue;
            }
            String candidate = line.substring(0, line.length() - " FAILED".length()).strip();
            if (candidate.contains(" > ") && !found.contains(candidate)) {
                found.add(candidate);
            }
        }
        return found;
    }

    private static List<String> groups(Pattern pattern, String text) {
        List<String> found = new ArrayList<>();
        Matcher matcher = pattern.matcher(text);
        while (matcher.find()) {
            String value = matcher.group(1).strip();
            if (!found.contains(value)) {
                found.add(value);
            }
        }
        return found;
    }

    record Summary(boolean passed, List<String> failedTasks, List<String> failedTests, List<String> coverageViolations) {

        Map<String, Object> toMap(Path log, boolean dockerLess) {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("result", passed ? "PASS" : "FAIL");
            map.put("dockerLess", dockerLess);
            map.put("failedTasks", failedTasks);
            map.put("failedTests", failedTests);
            map.put("coverageViolations", coverageViolations);
            map.put("log", log.toString());
            return map;
        }

        String render(Path log, boolean dockerLess) {
            StringBuilder text = new StringBuilder();
            text.append("============================================================\n");
            text.append(" ARCHFORGE VERIFY").append(dockerLess ? " (docker-less: slow tests and coverage floors skipped)" : "")
                    .append('\n');
            failedTasks.forEach(task -> text.append(" [FAIL] task ").append(task).append('\n'));
            failedTests.forEach(test -> text.append(" [FAIL] test ").append(test).append('\n'));
            coverageViolations.forEach(rule -> text.append(" [FAIL] coverage ").append(rule).append('\n'));
            text.append(" Result: ").append(passed ? "PASS" : "FAIL").append('\n');
            text.append(" Full output: ").append(log).append('\n');
            text.append("============================================================");
            return text.toString();
        }
    }
}
