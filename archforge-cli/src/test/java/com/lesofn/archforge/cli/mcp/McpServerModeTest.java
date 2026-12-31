package com.lesofn.archforge.cli.mcp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lesofn.archforge.cli.proc.ProcessRunner;
import com.lesofn.archforge.common.utils.jackson.JsonUtil;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class McpServerModeTest {

    private final List<List<String>> invocations = new ArrayList<>();

    private McpServerMode.CliInvoker answering(int exitCode, String output) {
        return args -> {
            invocations.add(args);
            return new ProcessRunner.RunResult(exitCode, output);
        };
    }

    private static JsonNode parse(@Nullable String json) {
        if (json == null) {
            throw new AssertionError("the server did not answer");
        }
        return JsonUtil.getObjectMapper().readTree(json);
    }

    @Test
    void everyToolHasADescriptionAnAgentCanChooseByAndAnObjectSchema() {
        JsonNode tools = parse(McpServerMode.toolsListResponse()).path("result").path("tools");
        assertEquals(McpServerMode.TOOLS.size(), tools.size());
        for (JsonNode tool : tools) {
            String name = tool.path("name").asString();
            assertNotEquals(name, tool.path("description").asString(), name + " is described by its own name");
            assertTrue(tool.path("description").asString().length() >= 30, name + " needs a real description");
            assertEquals("object", tool.path("inputSchema").path("type").asString());
        }
    }

    @Test
    void environmentLifecycleCommandsRemainHumanRun() {
        List<String> names = McpServerMode.TOOLS.stream().map(McpServerMode.Tool::name).toList();
        for (String mutating : List.of("up", "down", "db_backup", "db_recovery", "db_restore", "skill_install")) {
            assertFalse(names.contains(mutating), mutating + " must stay a human-run CLI command");
        }
        assertTrue(names.containsAll(List.of("project_info", "skill_list", "doctor", "status", "verify", "meta_check",
                "codegen_plan")));
    }

    @Test
    void ignoresBlankLinesAndNotificationsWithoutReplying() {
        assertNull(McpServerMode.handleLine(""));
        assertNull(McpServerMode.handleLine("   "));
        assertNull(McpServerMode.handleLine("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}"));
    }

    @Test
    void echoesRequestIdForInitializeAndToolsList() {
        JsonNode init = parse(McpServerMode.handleLine("{\"jsonrpc\":\"2.0\",\"id\":42,\"method\":\"initialize\"}"));
        assertEquals(42, init.path("id").asInt());
        assertEquals("2024-11-05", init.path("result").path("protocolVersion").asString());

        JsonNode list = parse(McpServerMode.handleLine("{\"jsonrpc\":\"2.0\",\"id\":\"req-2\",\"method\":\"tools/list\"}"));
        assertEquals("req-2", list.path("id").asString());
        assertEquals(McpServerMode.TOOLS.size(), list.path("result").path("tools").size());
    }

    @Test
    void toolsCallRunsTheMappedCliCommandAndReturnsItsOutput() {
        String response = McpServerMode.handleLine(
                "{\"jsonrpc\":\"2.0\",\"id\":7,\"method\":\"tools/call\"," +
                        "\"params\":{\"name\":\"verify\",\"arguments\":{\"dockerLess\":true}}}",
                answering(0, "{\"result\":\"PASS\"}"));

        assertEquals(List.of(List.of("verify", "--json", "--docker-less")), invocations);
        JsonNode result = parse(response).path("result");
        assertFalse(result.path("isError").asBoolean());
        assertEquals("text", result.path("content").get(0).path("type").asString());
        assertEquals("{\"result\":\"PASS\"}", result.path("content").get(0).path("text").asString());
    }

    @Test
    void aFailingCommandIsAToolErrorNotAProtocolError() {
        String response = McpServerMode.handleLine(
                "{\"jsonrpc\":\"2.0\",\"id\":8,\"method\":\"tools/call\",\"params\":{\"name\":\"verify\"}}",
                answering(1, "{\"result\":\"FAIL\"}"));

        assertEquals(List.of(List.of("verify", "--json")), invocations);
        JsonNode node = parse(response);
        assertTrue(node.path("error").isMissingNode());
        assertTrue(node.path("result").path("isError").asBoolean());
    }

    @Test
    void anUnknownToolIsAnInvalidParamsErrorAndRunsNothing() {
        // the tool name is user input: "initialize" as a name must not be routed anywhere
        String response = McpServerMode.handleLine(
                "{\"jsonrpc\":\"2.0\",\"id\":9,\"method\":\"tools/call\",\"params\":{\"name\":\"initialize\"}}",
                answering(0, "unused"));

        assertEquals(List.of(), invocations);
        JsonNode node = parse(response);
        assertEquals(9, node.path("id").asInt());
        assertEquals(-32602, node.path("error").path("code").asInt());
    }

    @Test
    void unknownMethodsStayMethodNotFound() {
        JsonNode node = parse(McpServerMode.handleLine("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"resources/list\"}"));
        assertEquals(-32601, node.path("error").path("code").asInt());
    }

    @Test
    void codegenPlanIsADryRunAndRejectsAnythingThatIsNotATableCode() {
        McpServerMode.handleLine(
                "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\"," +
                        "\"params\":{\"name\":\"codegen_plan\",\"arguments\":{\"table\":\"order_note\"}}}",
                answering(0, "{}"));
        assertEquals(List.of(List.of("meta", "generate", "--table", "order_note", "--dry-run", "--json")), invocations);

        invocations.clear();
        JsonNode rejected = parse(McpServerMode.handleLine(
                "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/call\"," +
                        "\"params\":{\"name\":\"codegen_plan\",\"arguments\":{\"table\":\"x --refresh\"}}}",
                answering(0, "{}")));
        assertEquals(List.of(), invocations);
        assertTrue(rejected.path("result").path("isError").asBoolean());
    }

    @Test
    void generationPreviewsByDefaultAndWritesOnlyWithABooleanApply() {
        callTool("codegen_generate", "{\"table\":\"order_note\"}", answering(0, "preview"));
        callTool("codegen_generate", "{\"table\":\"order_note\",\"apply\":\"true\"}", answering(0, "preview"));
        callTool("codegen_generate", "{\"table\":\"order_note\",\"apply\":true,\"refresh\":true}", answering(0, "applied"));
        assertEquals(List.of(
                List.of("meta", "generate", "--table", "order_note", "--dry-run", "--json"),
                List.of("meta", "generate", "--table", "order_note", "--dry-run", "--json"),
                List.of("meta", "generate", "--table", "order_note", "--refresh", "--apply", "--json")), invocations);
        assertTrue(callTool("codegen_generate", "{\"table\":\"../escape\",\"apply\":true}", answering(0, "unused"))
                .path("result").path("isError").asBoolean());
        assertEquals(3, invocations.size());
    }

    @Test
    void migrationRequiresAnExplicitTargetAndApplyDefaultsToPreview() {
        assertTrue(callTool("migration_apply", "{}", answering(0, "unused")).path("result").path("isError").asBoolean());
        assertTrue(callTool("migration_apply", "{\"target\":\"module; shell\"}", answering(0, "unused"))
                .path("result").path("isError").asBoolean());
        assertEquals(List.of(), invocations);
        callTool("migration_apply", "{\"target\":\"all\"}", answering(0, "preview"));
        JsonNode failed = callTool("migration_apply", "{\"target\":\"all\",\"apply\":true}", answering(7, "migration failed"));
        assertEquals(List.of(List.of("db", "migrate", "--target", "all", "--json"),
                List.of("db", "migrate", "--target", "all", "--json", "--apply")), invocations);
        assertTrue(failed.path("result").path("isError").asBoolean());
        assertEquals("migration failed", failed.path("result").path("content").get(0).path("text").asString());
    }

    @Test
    void childProcessStartFailureIsReturnedAsAToolError() {
        JsonNode result = callTool("migration_apply", "{\"target\":\"all\",\"apply\":true}", args -> {
            throw new IllegalStateException("process unavailable");
        });
        assertTrue(result.path("result").path("isError").asBoolean());
        assertTrue(result.path("result").path("content").get(0).path("text").asString().contains("process unavailable"));
    }

    private static JsonNode callTool(String name, String arguments, McpServerMode.CliInvoker invoker) {
        return parse(McpServerMode.handleLine(
                "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\",\"params\":{\"name\":\"" + name +
                        "\",\"arguments\":" + arguments + "}}", invoker));
    }

}
