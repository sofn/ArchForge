package com.lesofn.archforge.server.admin.service.chat;

import static org.junit.jupiter.api.Assertions.assertFalse;

import com.lesofn.archforge.infrastructure.config.ArchForgeProperties;
import org.junit.jupiter.api.Test;

class ChatAiServiceTest {

    @Test
    void configStatusReportsUnconfiguredWhenApiKeyBlank() {
        ArchForgeProperties properties = new ArchForgeProperties();
        properties.getLlm().setApiKey("");
        ChatAiService service = new ChatAiService(properties, org.mockito.Mockito.mock(
                org.springframework.data.redis.core.StringRedisTemplate.class));
        assertFalse(Boolean.TRUE.equals(service.configStatus().get("configured")));
    }

}
