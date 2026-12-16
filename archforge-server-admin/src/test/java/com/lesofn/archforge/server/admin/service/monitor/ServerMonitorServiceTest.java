package com.lesofn.archforge.server.admin.service.monitor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The service is the only user of OSHI, and nothing exercised it: the OSHI 6 → 7 upgrade could only be checked by
 * hand. It reads the real machine, so the test asserts shape, not values.
 */
class ServerMonitorServiceTest {

    @Test
    void reportsEverySectionOfTheMachine() {
        Map<String, Object> info = new ServerMonitorService().getServerInfo();

        assertEquals(List.of("cpu", "memory", "jvm", "os", "disks"), List.copyOf(info.keySet()));
        for (String section : List.of("cpu", "memory", "jvm", "os")) {
            assertFalse(section(info, section).isEmpty(), section + " is empty");
        }
        assertTrue(info.get("disks") instanceof Collection<?>);
        assertTrue(section(info, "cpu").get("logicalCount") instanceof Number count && count.intValue() > 0);
    }

    private static Map<?, ?> section(Map<String, Object> info, String name) {
        return info.get(name) instanceof Map<?, ?> map ? map : Map.of();
    }
}
