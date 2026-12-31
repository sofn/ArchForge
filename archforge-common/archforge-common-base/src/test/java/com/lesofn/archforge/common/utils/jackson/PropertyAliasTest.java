package com.lesofn.archforge.common.utils.jackson;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.annotation.JsonSetter;
import tools.jackson.databind.DatabindException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PropertyAliasTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"current\":true,\"old\":false}", "{\"old\":false,\"current\":true}",
            "{\"current\":null,\"old\":false}", "{\"old\":null,\"current\":false}"
    })
    void rejectsConflictingNamesRegardlessOfOrderOrNull(String input) {
        assertThrows(DatabindException.class, () -> mapper.readValue(input, Flags.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"old\":true}", "{\"old\":true,\"current\":true}", "{\"current\":true,\"old\":true}"
    })
    void acceptsMatchingInputAndEmitsOnlyCanonicalName(String input) throws Exception {
        Flags flags = mapper.readValue(input, Flags.class);
        JsonNode output = mapper.valueToTree(flags);
        assertTrue(output.path("current").asBoolean());
        assertFalse(output.has("old"));
    }

    @Test
    void acceptsMatchingNullsAndRejectsUnknownNames() throws Exception {
        Flags flags = mapper.readValue("{\"old\":null,\"current\":null}", Flags.class);
        assertNull(flags.getCurrent());
        PropertyAlias names = new PropertyAlias("current", "old");
        assertThrows(IllegalArgumentException.class, () -> names.read("other", false, true));
    }

    public static class Flags {
        private final PropertyAlias names = new PropertyAlias("current", "old");
        private @Nullable Boolean current;

        public @Nullable Boolean getCurrent() { return current; }

        @JsonSetter("current")
        public void readCurrent(@Nullable Boolean value) {
            current = names.read("current", current, value);
        }

        @JsonSetter("old")
        public void readOld(@Nullable Boolean value) {
            current = names.read("old", current, value);
        }
    }
}
