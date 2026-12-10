package com.example.tukumo_tyou;

import java.util.Set;
import java.util.stream.Collectors;

import io.modelcontextprotocol.server.McpSyncServer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(properties = "spring.ai.mcp.server.enabled=true")
class McpRegistryTest extends ScopedRegressionTest {
    @Autowired McpSyncServer server;

    @Test
    void localRegistryContainsExistingToolsAndWeeklySummary() {
        Set<String> names = server.listTools().stream().map(tool -> tool.name()).collect(Collectors.toSet());
        assertEquals(Set.of("list_todos", "get_todo", "add_todo", "update_todo", "complete_todo",
                "delete_todo", "find_free_days", "summarize_week"), names);
    }
}
