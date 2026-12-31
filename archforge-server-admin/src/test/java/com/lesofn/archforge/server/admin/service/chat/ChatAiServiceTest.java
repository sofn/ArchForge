package com.lesofn.archforge.server.admin.service.chat;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.lesofn.archforge.common.utils.jackson.JsonUtil;
import com.lesofn.archforge.infrastructure.config.ArchForgeProperties;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.ListOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

class ChatAiServiceTest {

    @Test
    void configStatusReportsUnconfiguredWhenApiKeyBlank() {
        ArchForgeProperties properties = new ArchForgeProperties();
        properties.getLlm().setApiKey("");
        ChatAiService service = new ChatAiService(properties, org.mockito.Mockito.mock(
                org.springframework.data.redis.core.StringRedisTemplate.class));
        assertFalse(Boolean.TRUE.equals(service.configStatus().get("configured")));
    }

    @Test
    void savesOneCompleteTurnOnlyAfterAnExplicitProviderCompletion() throws Exception {
        try (LlmStreamClientTest.Fixture fixture = new LlmStreamClientTest.Fixture(exchange -> {
            exchange.getResponseHeaders().set("Content-Type", "text/event-stream");
            exchange.sendResponseHeaders(200, 0);
            try (exchange) {
                exchange.getResponseBody().write((LlmStreamClientTest.delta(false, "finished") +
                        LlmStreamClientTest.done(false)).getBytes(StandardCharsets.UTF_8));
            }
        })) {
            StringRedisTemplate redis = mock(StringRedisTemplate.class);
            ListOperations<String, String> lists = mock();
            when(redis.opsForList()).thenReturn(lists);
            when(lists.indexOf("chat:sessions:7", "session")).thenReturn(0L);
            List<String> saved = new ArrayList<>();
            doAnswer(invocation -> {
                Collection<String> values = invocation.getArgument(1);
                saved.addAll(values);
                return 2L;
            }).when(lists).rightPushAll(eq("chat:messages:7:session"), anyCollection());
            ArchForgeProperties properties = new ArchForgeProperties();
            properties.setLlm(fixture.config("openai"));
            SseEmitter emitter = mock(SseEmitter.class);
            ChatAiService service = new ChatAiService(properties, redis);
            service.complete(emitter, properties.getLlm(), 7L, "session", "hello",
                    List.of(Map.of("role", "user", "content", "hello")), new LlmStreamClient.StreamHandle());
            assertEquals(2, saved.size());
            assertEquals("user", JsonUtil.getObjectMapper().readTree(saved.getFirst()).path("role").asString());
            assertEquals("finished", JsonUtil.getObjectMapper().readTree(saved.getLast()).path("content").asString());
            verify(emitter).complete();
            verify(emitter, never()).completeWithError(any());
        }
    }

    @Test
    void reportsUpstreamFailureWithoutSavingPartialTurnsOrPrivateErrorText() throws Exception {
        try (LlmStreamClientTest.Fixture fixture = new LlmStreamClientTest.Fixture(exchange -> {
            exchange.getResponseHeaders().set("Content-Type", "text/event-stream");
            exchange.sendResponseHeaders(200, 0);
            try (exchange) {
                exchange.getResponseBody().write((LlmStreamClientTest.delta(false, "partial") +
                        "event: error\ndata: {\"error\":\"private upstream details\"}\n\n").getBytes(StandardCharsets.UTF_8));
            }
        })) {
            StringRedisTemplate redis = mock(StringRedisTemplate.class);
            ListOperations<String, String> lists = mock();
            when(redis.opsForList()).thenReturn(lists);
            ArchForgeProperties properties = new ArchForgeProperties();
            properties.setLlm(fixture.config("openai"));
            List<String> events = new ArrayList<>();
            SseEmitter emitter = mock(SseEmitter.class);
            doAnswer(invocation -> {
                SseEmitter.SseEventBuilder event = invocation.getArgument(0);
                event.build().forEach(item -> events.add(String.valueOf(item.getData())));
                return null;
            }).when(emitter).send(any(SseEmitter.SseEventBuilder.class));
            new ChatAiService(properties, redis).complete(emitter, properties.getLlm(), 7L, "session", "hello",
                    List.of(Map.of("role", "user", "content", "hello")), new LlmStreamClient.StreamHandle());
            verify(lists, never()).rightPushAll(anyString(), anyCollection());
            verify(emitter).completeWithError(any());
            assertTrue(events.stream().anyMatch(value -> value.contains("event:error")));
            assertFalse(events.stream().anyMatch(value -> value.contains("private upstream details")));
            assertFalse(events.stream().anyMatch(value -> value.contains("event:done")));
        }
    }

    @Test
    void cancelledStreamDoesNotSaveOrReportSuccessfulCompletion() throws Exception {
        try (LlmStreamClientTest.Fixture fixture = new LlmStreamClientTest.Fixture(exchange -> exchange.close())) {
            StringRedisTemplate redis = mock(StringRedisTemplate.class);
            ListOperations<String, String> lists = mock();
            when(redis.opsForList()).thenReturn(lists);
            ArchForgeProperties properties = new ArchForgeProperties();
            properties.setLlm(fixture.config("openai"));
            SseEmitter emitter = mock(SseEmitter.class);
            LlmStreamClient.StreamHandle handle = new LlmStreamClient.StreamHandle();
            handle.close();
            new ChatAiService(properties, redis).complete(emitter, properties.getLlm(), 7L, "session", "hello",
                    List.of(Map.of("role", "user", "content", "hello")), handle);
            verify(lists, never()).rightPushAll(anyString(), anyCollection());
            verify(emitter, never()).complete();
            verify(emitter, never()).completeWithError(any());
        }
    }

}
