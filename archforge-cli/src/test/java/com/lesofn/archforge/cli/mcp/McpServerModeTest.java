package com.lesofn.archforge.cli.mcp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lesofn.archforge.common.utils.jackson.JsonUtil;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class McpServerModeTest {

    @Test
    void toolsListContainsSevenPhaseOneToolsWithInputSchema() {
        String json = McpServerMode.toolsListResponse();
        JsonNode root = JsonUtil.getObjectMapper().readTree(json);
        JsonNode tools = root.path("result").path("tools");
        assertEquals(7, tools.size());
        for (int i = 0; i < McpServerMode.TOOLS.size(); i++) {
            assertEquals(McpServerMode.TOOLS.get(i), tools.get(i).path("name").asString());
            assertEquals("object", tools.get(i).path("inputSchema").path("type").asString());
        }
    }

    @Test
    void ignoresBlankLinesAndNotificationsWithoutReplying() {
        assertNull(McpServerMode.handleLine(""));
        assertNull(McpServerMode.handleLine("   "));
        assertNull(McpServerMode.handleLine("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}"));
    }

    @Test
    void echoesRequestIdForInitializeToolsListAndErrors() {
        String init = McpServerMode.handleLine("{\"jsonrpc\":\"2.0\",\"id\":42,\"method\":\"initialize\"}");
        assertNotNull(init);
        JsonNode initNode = JsonUtil.getObjectMapper().readTree(init);
        assertEquals(42, initNode.path("id").asInt());
        assertEquals("2024-11-05", initNode.path("result").path("protocolVersion").asString());

        String list = McpServerMode.handleLine("{\"jsonrpc\":\"2.0\",\"id\":\"req-2\",\"method\":\"tools/list\"}");
        assertNotNull(list);
        JsonNode listNode = JsonUtil.getObjectMapper().readTree(list);
        assertEquals("req-2", listNode.path("id").asString());
        assertEquals(7, listNode.path("result").path("tools").size());

        // Parameters mentioning "initialize" must not misroute a tools/call request
        String unimpl = McpServerMode.handleLine(
                "{\"jsonrpc\":\"2.0\",\"id\":9,\"method\":\"tools/call\",\"params\":{\"name\":\"initialize\"}}");
        assertNotNull(unimpl);
        JsonNode errNode = JsonUtil.getObjectMapper().readTree(unimpl);
        assertEquals(9, errNode.path("id").asInt());
        assertEquals(-32601, errNode.path("error").path("code").asInt());
        assertTrue(errNode.path("error").path("message").asString().contains("tools/call"));
    }
}
