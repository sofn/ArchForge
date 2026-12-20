package com.lesofn.archforge.cli.mcp;

import com.lesofn.archforge.common.utils.jackson.JsonUtil;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.IntNode;

/**
 * Minimal stdio JSON-RPC 2.0 MCP server exposing Phase 1 tools.
 */
public final class McpServerMode {

    static final List<String> TOOLS = List.of(
            "skill_list", "skill_install", "project_info", "up", "down", "db_backup", "db_recovery");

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

    /**
     * Handles one JSON-RPC 2.0 line. Returns {@code null} for blank lines and notifications
     * (messages without an {@code id}, such as {@code notifications/initialized}), which JSON-RPC
     * 2.0 §4.1 forbids answering.
     */
    static @Nullable String handleLine(String line) {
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
        boolean isNotification = idNode == null || idNode.isMissingNode();
        if (isNotification) {
            return null;
        }
        JsonNode methodNode = request.get("method");
        String method = methodNode != null && methodNode.isString() ? methodNode.asString() : "";
        return switch (method) {
            case "initialize" -> initializeResponse(idNode);
            case "tools/list" -> toolsListResponse(idNode);
            case "ping" -> successResponse(idNode, Map.of());
            default -> errorResponse(idNode, -32601, "Method not implemented in Phase 1: " + method);
        };
    }

    static String toolsListResponse() {
        return toolsListResponse(IntNode.valueOf(1));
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
        Map<String, Object> emptySchema = new LinkedHashMap<>();
        emptySchema.put("type", "object");
        emptySchema.put("properties", Map.of());
        for (String name : TOOLS) {
            Map<String, Object> tool = new LinkedHashMap<>();
            tool.put("name", name);
            tool.put("description", name);
            tool.put("inputSchema", emptySchema);
            tools.add(tool);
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
