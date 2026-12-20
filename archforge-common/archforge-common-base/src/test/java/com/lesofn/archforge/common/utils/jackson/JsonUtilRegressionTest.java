package com.lesofn.archforge.common.utils.jackson;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lesofn.archforge.common.sensitive.Sensitive;
import com.lesofn.archforge.common.sensitive.SensitiveType;
import java.math.BigInteger;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class JsonUtilRegressionTest {

    record SampleUser(String name, int age) {
    }

    record ContactPayload(@Sensitive(SensitiveType.PHONE) String phone) {
    }

    @Test
    void getAsObjectAndGetAsListConvertNestedNodesUnderJackson3() {
        String json = "{\"user\":{\"name\":\"alice\",\"age\":30},\"ids\":[1,2,3],\"empty\":null}";

        SampleUser user = JsonUtil.getAsObject(json, "user", SampleUser.class);
        assertNotNull(user);
        assertEquals("alice", user.name());
        assertEquals(30, user.age());
        assertNull(JsonUtil.getAsObject(json, "empty", SampleUser.class));

        List<Integer> ids = JsonUtil.getAsList(json, "ids", Integer.class);
        assertEquals(List.of(1, 2, 3), ids);
        assertEquals(List.of(), JsonUtil.getAsList(json, "empty", Integer.class));
    }

    @Test
    void getAsBigIntegerAndNullNodesReturnSafeDefaults() {
        assertEquals(BigInteger.ZERO, JsonUtil.getAsBigInteger("", "k"));
        assertEquals(BigInteger.ZERO, JsonUtil.getAsBigInteger("{}", "missing"));
        assertEquals(BigInteger.ZERO, JsonUtil.getAsBigInteger("{\"k\":null}", "k"));
        assertEquals(new BigInteger("12345678901234567890"),
                JsonUtil.getAsBigInteger("{\"k\":12345678901234567890}", "k"));

        assertNull(JsonUtil.getAsString("{\"k\":null}", "k"));
        assertEquals(0, JsonUtil.getAsInt("{\"k\":null}", "k"));
        assertEquals(0L, JsonUtil.getAsLong("{\"k\":null}", "k"));
        assertFalse(JsonUtil.getAsBoolean("{\"k\":null}", "k"));
    }

    @Test
    void isJsonRejectsEmptyAndBlankStringsAndNonNumericNumbers() {
        assertFalse(JsonUtil.isJson(""));
        assertFalse(JsonUtil.isJson("   "));
        assertFalse(JsonUtil.isJson(null));
        assertTrue(JsonUtil.isJson("{\"ok\":true}"));

        assertThrows(RuntimeException.class, () -> JsonUtil.fromMap("{\"amount\":NaN}"));
        assertThrows(RuntimeException.class, () -> JsonUtil.httpObjectMapper().readValue("{\"amount\":Infinity}", Map.class));
    }

    @Test
    void internalMapperPreservesRawValuesWhileHttpMapperMasksSensitiveFields() {
        ContactPayload payload = new ContactPayload("13812345678");

        String persisted = JsonUtil.to(payload);
        assertTrue(persisted.contains("13812345678"), "internal persistence mapper must not mask PII: " + persisted);

        String httpJson = JsonUtil.httpObjectMapper().writeValueAsString(payload);
        assertFalse(httpJson.contains("13812345678"), "HTTP mapper must mask @Sensitive phone: " + httpJson);
        assertTrue(httpJson.contains("138****5678"), "unexpected masked output: " + httpJson);
    }

    @Test
    void toFileWritesValidRoundTrippableJsonAndUpdateDoesNotDoubleEncode(
            @org.junit.jupiter.api.io.TempDir java.nio.file.Path tempDir)
            throws Exception {
        java.nio.file.Path listFile = tempDir.resolve("list.json");
        JsonUtil.toFile(listFile.toString(), List.of("a", "b"));
        assertEquals(List.of("a", "b"), JsonUtil.fromList(listFile.toFile(), String.class));

        java.nio.file.Path nullFile = tempDir.resolve("null.json");
        JsonUtil.toFile(nullFile.toString(), (Object) null);
        assertEquals("null", java.nio.file.Files.readString(nullFile));

        String updated = JsonUtil.update("{\"id\":1}", "user", new SampleUser("bob", 25));
        SampleUser roundTripped = JsonUtil.getAsObject(updated, "user", SampleUser.class);
        assertNotNull(roundTripped);
        assertEquals("bob", roundTripped.name());
        assertEquals(25, roundTripped.age());

        assertThrows(RuntimeException.class, () -> JsonUtil.update("[1,2]", "k", "v"));
    }

    static final class CyclicPayload {
        public CyclicPayload getSelf() { return this; }

        @Override
        public String toString() {
            return "SUPER_SECRET_PASSWORD_123";
        }
    }

    @Test
    void handlesBlankStringsNullJsonAndAvoidsLeakingPayloadsOnSerializationError(
            @org.junit.jupiter.api.io.TempDir java.nio.file.Path tempDir) {
        assertNull(JsonUtil.from("   ", SampleUser.class));
        assertEquals(List.of(), JsonUtil.fromList("   ", String.class));
        assertEquals(Map.of(), JsonUtil.fromMap("   "));
        assertNull(JsonUtil.getAsJsonObject(null, "k"));
        assertNull(JsonUtil.getAsJsonObject("   ", "k"));

        CyclicPayload unserializable = new CyclicPayload();
        RuntimeException err = assertThrows(RuntimeException.class, () -> JsonUtil.to(unserializable));
        String message = String.valueOf(err.getMessage());
        assertFalse(message.contains("SUPER_SECRET_PASSWORD_123"),
                "Serialization exception must not leak raw toString payload: " + message);

        java.io.File missing = tempDir.resolve("archforge-missing.json").toFile();
        RuntimeException missingFileErr = assertThrows(RuntimeException.class,
                () -> JsonUtil.from(missing, SampleUser.class));
        assertTrue(String.valueOf(missingFileErr.getMessage()).contains("file: " + missing.getPath()));
    }
}
