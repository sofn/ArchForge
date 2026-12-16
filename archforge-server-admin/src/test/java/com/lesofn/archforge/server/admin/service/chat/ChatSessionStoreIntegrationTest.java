package com.lesofn.archforge.server.admin.service.chat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.lesofn.archforge.common.persistence.testsupport.AbstractIntegrationTest;
import com.lesofn.archforge.infrastructure.config.ArchForgeProperties;
import com.lesofn.archforge.server.admin.Application;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * Chat sessions lived in one JVM's heap: a restart lost them, a second instance answered "session not found", and
 * nothing bounded how many sessions or messages an account could pile up.
 */
@SpringBootTest(classes = Application.class)
class ChatSessionStoreIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private ChatAiService service;

    @Autowired
    private ArchForgeProperties properties;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @Test
    void anotherInstanceSeesTheSession() {
        String session = service.createSession(9001L);
        service.append(9001L, session, "user", "hello");

        ChatAiService otherInstance = new ChatAiService(properties, redisTemplate);

        assertEquals(List.of(Map.of("role", "user", "content", "hello")), otherInstance.messages(9001L, session));
        assertEquals(List.of(session), otherInstance.sessionIds(9001L));
    }

    @Test
    void theOldestSessionGoesWhenAnAccountHasMoreThanTwenty() {
        String first = service.createSession(9002L);
        for (int i = 0; i < 20; i++) {
            service.createSession(9002L);
        }

        assertEquals(20, service.sessionIds(9002L).size());
        assertFalse(service.sessionIds(9002L).contains(first));
        assertThrows(ChatAiException.class, () -> service.messages(9002L, first));
    }

    @Test
    void aSessionKeepsItsNewestHundredMessages() {
        String session = service.createSession(9003L);
        for (int i = 1; i <= 101; i++) {
            service.append(9003L, session, "user", "message " + i);
        }

        List<Map<String, String>> messages = service.messages(9003L, session);
        assertEquals(100, messages.size());
        assertEquals("message 2", messages.get(0).get("content"));
        assertEquals("message 101", messages.get(99).get("content"));
    }

    @Test
    void oneAccountCannotReadAnothersSession() {
        String session = service.createSession(9004L);

        assertThrows(ChatAiException.class, () -> service.messages(9005L, session));
    }
}
