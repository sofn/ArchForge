package com.lesofn.archforge.cli.mcp;

import com.lesofn.archforge.cli.config.ProjectPaths;
import com.lesofn.archforge.cli.proc.ProcessRunner;
import com.lesofn.archforge.common.utils.jackson.JsonUtil;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.CodeSource;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.IntNode;

/**
 * Stdio JSON-RPC 2.0 MCP server. Read, verify and bounded preview/apply tools share the CLI; commands
 * that change the environment (up, down, db restore, …) stay human-run.
 *
 * <p>
 * A tool call runs the CLI as a child process and captures its output: the commands print straight to stdout, which
 * in this mode is the protocol channel.
 */
public final class McpServerMode {

    /** Runs {@code archforge <args>} and returns its exit code and combined output. */
    @FunctionalInterface
    public interface CliInvoker {
        ProcessRunner.RunResult invoke(List<String> args);
    }

    @FunctionalInterface
    interface ToolHandler {
        ToolResult call(@Nullable JsonNode arguments, CliInvoker cli);
    }

    record ToolResult(boolean error, String text) {
    }

    record Tool(String name, String description, Map<String, Object> inputSchema, ToolHandler handler) {
    }

    static final List<Tool> TOOLS = List.of(
            new Tool("project_info", "The machine-readable project map (repos.yaml): repositories, Gradle modules, ports, contract files.", schema(
                    Map.of()), (arguments, cli) -> repoFile("repos.yaml")),
            new Tool("skill_list", "The index of agent skills (.agents/skills/index.yaml): id, file, and when to load each one.", schema(
                    Map.of()), (arguments, cli) -> repoFile(".agents/skills/index.yaml")),
            new Tool("doctor", "Check the local environment: JDK, docker, compose, pnpm, node, ports, sibling repositories, .env.", schema(
                    Map.of()), (arguments, cli) -> run(cli, List.of("doctor"))),
            new Tool("status", "Which dev processes are alive and what the compose containers are doing.", schema(Map.of()), (
                    arguments, cli) -> run(cli, List.of("status"))),
            new Tool("verify", "Run every gate (compile, static analysis, tests, ArchUnit). Takes minutes. Returns a JSON summary:" +
                    " result, failedTasks, failedTests, coverageViolations, log.", schema(Map.of("dockerLess", Map.of("type",
                            "boolean", "description",
                            "Skip the container-backed tests and the coverage floors (use without Docker)"))), (arguments,
                                    cli) -> run(cli, flag(arguments, "dockerLess")
                                            ? List.of("verify", "--json", "--docker-less")
                                            : List.of("verify", "--json"))),
            new Tool("meta_check", "Compare the meta-table definition YAML files with the database; fails on drift. Needs the dev database.", schema(
                    Map.of()), (arguments, cli) -> run(cli, List.of("meta", "check"))),
            new Tool("codegen_plan", "Preview what the code generator would write for a meta-table definition: the file plan and the" +
                    " wiring steps that follow. Writes nothing.", requiredSchema(Map.of("table", Map.of("type", "string",
                            "description",
                            "tableCode of project-definition/meta/<tableCode>.yaml")), "table"), (arguments, cli) -> {
                                String table = arguments == null ? "" : text(arguments.get("table"));
                                return table.matches("[a-z][a-z0-9_]*")
                                        ? run(cli, List.of("meta", "generate", "--table", table, "--dry-run", "--json"))
                                        : new ToolResult(true, "table must be a tableCode: lowercase letters, digits, underscores");
                            }),
            new Tool("codegen_generate", "Preview generation from a repository meta-table definition. Explicit apply:true writes only" +
                    " generator-owned unchanged files; modified files and existing migrations are preserved.", requiredSchema(
                            Map.of("table", Map.of("type", "string", "description", "Definition tableCode"),
                                    "apply", Map.of("type", "boolean", "default", false),
                                    "refresh", Map.of("type", "boolean", "default", false)), "table"), McpServerMode::generate),
            new Tool("migration_apply", "Preview local root/module Flyway files without a database connection. Requires target:all;" +
                    " only explicit apply:true runs the module-aware aggregate with independent history tables.", requiredSchema(
                            Map.of("target", Map.of("type", "string", "enum", List.of("all")),
                                    "apply", Map.of("type", "boolean", "default", false)), "target"), McpServerMode::migrate));

    private static final ObjectMapper MAPPER = JsonUtil.getObjectMapper();

    private McpServerMode() {
    }

    public static void run() throws Exception {
        BufferedReader reader = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        String line;
        while ((line = reader.readLine()) != null) {
            String response = handleLine(line);
            if (response != null) {
                System.out.println(response);
                System.out.flush();
            }
        }
    }

    static @Nullable String handleLine(String line) {
        return handleLine(line, McpServerMode::invokeSelf);
    }

    /**
     * Handles one JSON-RPC 2.0 line. Returns {@code null} for blank lines and notifications (messages without an
     * {@code id}, such as {@code notifications/initialized}), which JSON-RPC 2.0 §4.1 forbids answering.
     */
    static @Nullable String handleLine(String line, CliInvoker invoker) {
        if (line == null || line.isBlank()) {
            return null;
        }
        JsonNode request;
        try {
            request = MAPPER.readTree(line);
        } catch (Exception e) {
            return errorResponse(null, -32700, "Parse error");
        }
        if (request == null || !request.isObject()) {
            return errorResponse(null, -32600, "Invalid Request");
        }
        JsonNode idNode = request.get("id");
        if (idNode == null || idNode.isMissingNode()) {
            return null;
        }
        return switch (text(request.get("method"))) {
            case "initialize" -> initializeResponse(idNode);
            case "tools/list" -> toolsListResponse(idNode);
            case "tools/call" -> toolsCallResponse(idNode, request.get("params"), invoker);
            case "ping" -> successResponse(idNode, Map.of());
            default -> errorResponse(idNode, -32601, "Method not found: " + text(request.get("method")));
        };
    }

    static String toolsListResponse() {
        return toolsListResponse(IntNode.valueOf(1));
    }

    private static String toolsCallResponse(JsonNode idNode, @Nullable JsonNode params, CliInvoker invoker) {
        String name = params == null ? "" : text(params.get("name"));
        for (Tool tool : TOOLS) {
            if (tool.name().equals(name)) {
                ToolResult result;
                try {
                    result = tool.handler().call(params == null ? null : params.get("arguments"), invoker);
                } catch (RuntimeException e) {
                    result = new ToolResult(true, "Tool execution failed: " + e.getMessage());
                }
                Map<String, Object> content = new LinkedHashMap<>();
                content.put("type", "text");
                content.put("text", result.text());
                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put("content", List.of(content));
                payload.put("isError", result.error());
                return successResponse(idNode, payload);
            }
        }
        return errorResponse(idNode, -32602, "Unknown tool: " + name);
    }

    private static ToolResult generate(@Nullable JsonNode arguments, CliInvoker cli) {
        String table = arguments == null ? "" : text(arguments.get("table"));
        if (!table.matches("[a-z][a-z0-9_]{0,62}")) {
            return new ToolResult(true, "table must be a tableCode: lowercase letters, digits, underscores (max 63)");
        }
        List<String> args = new ArrayList<>(List.of("meta", "generate", "--table", table));
        if (flag(arguments, "refresh")) {
            args.add("--refresh");
        }
        args.add(flag(arguments, "apply") ? "--apply" : "--dry-run");
        args.add("--json");
        return run(cli, args);
    }

    private static ToolResult migrate(@Nullable JsonNode arguments, CliInvoker cli) {
        String target = arguments == null ? "" : text(arguments.get("target"));
        if (!"all".equals(target)) {
            return new ToolResult(true, "target must be explicitly set to all");
        }
        List<String> args = new ArrayList<>(List.of("db", "migrate", "--target", "all", "--json"));
        if (flag(arguments, "apply")) {
            args.add("--apply");
        }
        return run(cli, args);
    }

    private static ToolResult run(CliInvoker cli, List<String> args) {
        ProcessRunner.RunResult result = cli.invoke(args);
        return new ToolResult(result.exitCode() != 0, result.stdout());
    }

    private static ToolResult repoFile(String relativePath) {
        try {
            return new ToolResult(false, Files.readString(ProjectPaths.repoRoot().resolve(relativePath),
                    StandardCharsets.UTF_8));
        } catch (IOException e) {
            return new ToolResult(true, "cannot read " + relativePath + ": " + e.getMessage());
        }
    }

    /** Re-runs this jar with the given arguments, in the repository root. */
    private static ProcessRunner.RunResult invokeSelf(List<String> args) {
        List<String> command = new ArrayList<>();
        command.add(ProcessHandle.current().info().command().orElse("java"));
        command.add("--enable-preview");
        command.add("-jar");
        command.add(selfJar().toString());
        command.addAll(args);
        return new ProcessRunner().runCapture(command, ProjectPaths.repoRoot(), true);
    }

    private static Path selfJar() {
        CodeSource source = McpServerMode.class.getProtectionDomain().getCodeSource();
        if (source == null) {
            throw new IllegalStateException("cannot locate the archforge-cli jar");
        }
        try {
            return Path.of(source.getLocation().toURI());
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean flag(@Nullable JsonNode arguments, String name) {
        JsonNode value = arguments == null ? null : arguments.get(name);
        return value != null && value.isBoolean() && value.booleanValue();
    }

    private static String text(@Nullable JsonNode node) {
        return node != null && node.isString() ? node.asString() : "";
    }

    private static Map<String, Object> schema(Map<String, Object> properties) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", properties);
        return schema;
    }

    private static Map<String, Object> requiredSchema(Map<String, Object> properties, String... required) {
        Map<String, Object> schema = schema(properties);
        schema.put("required", List.of(required));
        return schema;
    }

    private static String initializeResponse(JsonNode idNode) {
        String version = McpServerMode.class.getPackage().getImplementationVersion();
        Map<String, Object> serverInfo = new LinkedHashMap<>();
        serverInfo.put("name", "archforge-cli");
        serverInfo.put("version", version != null && !version.isBlank() ? version : "0.1.0");

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("protocolVersion", "2024-11-05");
        result.put("capabilities", Map.of("tools", Map.of()));
        result.put("serverInfo", serverInfo);
        return successResponse(idNode, result);
    }

    private static String toolsListResponse(JsonNode idNode) {
        List<Map<String, Object>> tools = new ArrayList<>(TOOLS.size());
        for (Tool tool : TOOLS) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("name", tool.name());
            entry.put("description", tool.description());
            entry.put("inputSchema", tool.inputSchema());
            tools.add(entry);
        }
        return successResponse(idNode, Map.of("tools", tools));
    }

    private static String successResponse(JsonNode idNode, Object result) {
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("jsonrpc", "2.0");
        envelope.put("id", idNode);
        envelope.put("result", result);
        return MAPPER.writeValueAsString(envelope);
    }

    private static String errorResponse(@Nullable JsonNode idNode, int code, String message) {
        Map<String, Object> error = new LinkedHashMap<>();
        error.put("code", code);
        error.put("message", message);
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("jsonrpc", "2.0");
        if (idNode != null) {
            envelope.put("id", idNode);
        }
        envelope.put("error", error);
        return MAPPER.writeValueAsString(envelope);
    }
}
