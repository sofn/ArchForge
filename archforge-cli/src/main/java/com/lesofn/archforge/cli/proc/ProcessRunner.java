package com.lesofn.archforge.cli.proc;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * Thin process wrapper used by CLI commands. Does not start a Spring context.
 */
public class ProcessRunner {

    private static volatile boolean verbose;

    /** Global `-v/--verbose`: echo every external command before running it. */
    public static void setVerbose(boolean value) {
        verbose = value;
    }

    private static void echo(List<String> command, Path workingDir) {
        if (verbose) {
            System.out.println("+ (cd " + workingDir + " && " + String.join(" ", command) + ")");
        }
    }

    public int run(List<String> command, Path workingDir) {
        return run(command, workingDir, Map.of(), false);
    }

    public int run(List<String> command, Path workingDir, Map<String, String> extraEnv, boolean inheritIo) {
        return run(command, workingDir, extraEnv, inheritIo, null, null);
    }

    public int run(List<String> command, Path workingDir, Map<String, String> extraEnv, boolean inheritIo,
            @Nullable Path stdoutFile) {
        return run(command, workingDir, extraEnv, inheritIo, stdoutFile, null);
    }

    public int run(List<String> command, Path workingDir, Map<String, String> extraEnv, boolean inheritIo,
            @Nullable Path stdoutFile, @Nullable Path stdinFile) {
        echo(command, workingDir);
        try {
            ProcessBuilder builder = new ProcessBuilder(new ArrayList<>(command));
            if (workingDir != null) {
                builder.directory(workingDir.toFile());
            }
            builder.environment().putAll(extraEnv);
            if (inheritIo) {
                builder.inheritIO();
            } else if (stdoutFile != null) {
                Path parent = stdoutFile.toAbsolutePath().getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                builder.redirectOutput(stdoutFile.toFile());
                builder.redirectError(ProcessBuilder.Redirect.INHERIT);
            } else {
                builder.redirectErrorStream(true);
            }
            if (stdinFile != null) {
                builder.redirectInput(stdinFile.toFile());
            }
            Process process = builder.start();
            if (!inheritIo && stdoutFile == null) {
                String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
                if (!output.isBlank()) {
                    System.out.print(output);
                    if (!output.endsWith(System.lineSeparator())) {
                        System.out.println();
                    }
                }
            }
            return process.waitFor();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while running: " + command, e);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to run: " + command, e);
        }
    }

    public int runWithStdin(
            List<String> command, Path workingDir, Map<String, String> extraEnv, String stdinContent) {
        echo(command, workingDir);
        try {
            ProcessBuilder builder = new ProcessBuilder(new ArrayList<>(command));
            if (workingDir != null) {
                builder.directory(workingDir.toFile());
            }
            builder.environment().putAll(extraEnv);
            builder.redirectErrorStream(true);
            Process process = builder.start();
            try (java.io.OutputStream stdin = process.getOutputStream()) {
                stdin.write(stdinContent.getBytes(StandardCharsets.UTF_8));
                stdin.flush();
            }
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (!output.isBlank()) {
                System.out.print(output);
                if (!output.endsWith(System.lineSeparator())) {
                    System.out.println();
                }
            }
            return process.waitFor();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while running: " + command, e);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to run: " + command, e);
        }
    }

    public record RunResult(int exitCode, String stdout) {
    }

    /** Runs silently and captures stdout — for checks like {@code compose ps -q}. */
    public RunResult runCapture(List<String> command, Path workingDir) {
        return runCapture(command, workingDir, false);
    }

    /** Captures stdout, optionally merging stderr (needed for {@code java -version}). */
    public RunResult runCapture(List<String> command, Path workingDir, boolean mergeError) {
        echo(command, workingDir);
        try {
            ProcessBuilder builder = new ProcessBuilder(new ArrayList<>(command));
            if (workingDir != null) {
                builder.directory(workingDir.toFile());
            }
            if (mergeError) {
                builder.redirectErrorStream(true);
            } else {
                builder.redirectError(ProcessBuilder.Redirect.DISCARD);
            }
            Process process = builder.start();
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            return new RunResult(process.waitFor(), output);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while running: " + command, e);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to run: " + command, e);
        }
    }

    public Process startDetached(List<String> command, Path workingDir, File logFile) {
        return startDetached(command, workingDir, logFile, Map.of());
    }

    public Process startDetached(List<String> command, Path workingDir, File logFile, Map<String, String> extraEnv) {
        echo(command, workingDir);
        try {
            ProcessBuilder builder = new ProcessBuilder(new ArrayList<>(command));
            if (workingDir != null) {
                builder.directory(workingDir.toFile());
            }
            builder.environment().putAll(extraEnv);
            builder.redirectErrorStream(true);
            if (logFile != null) {
                Path parent = logFile.toPath().toAbsolutePath().getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                builder.redirectOutput(ProcessBuilder.Redirect.appendTo(logFile));
            }
            return builder.start();
        } catch (IOException e) {
            throw new IllegalStateException("Failed to start: " + command, e);
        }
    }
}
