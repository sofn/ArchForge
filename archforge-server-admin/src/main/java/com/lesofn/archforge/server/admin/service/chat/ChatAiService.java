package com.lesofn.archforge.server.admin.service.chat;

import com.lesofn.archforge.common.utils.jackson.JsonUtil;
import com.lesofn.archforge.infrastructure.auth.LoginContext;
import com.lesofn.archforge.infrastructure.config.ArchForgeProperties;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Slf4j
@Service
@RequiredArgsConstructor
public class ChatAiService {

    private static final int MAX_SESSIONS_PER_USER = 20;
    private static final int MAX_MESSAGES_PER_SESSION = 100;
    /** Idle sessions expire, so the store cannot grow without bound either. */
    private static final Duration SESSION_TTL = Duration.ofDays(7);

    private final ArchForgeProperties properties;
    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper = JsonUtil.getObjectMapper();
    private final LlmStreamClient streamClient = new LlmStreamClient();

    public Map<String, Object> configStatus() {
        ArchForgeProperties.Llm llm = properties.getLlm();
        return Map.of(
                "provider", llm.getProvider() == null ? "openai" : llm.getProvider(),
                "model", llm.getModel() == null ? "" : llm.getModel(),
                "baseUrl", llm.getBaseUrl() == null ? "" : llm.getBaseUrl(),
                "configured", llm.getApiKey() != null && !llm.getApiKey().isBlank());
    }

    public Map<String, Object> createSession() {
        return Map.of("id", createSession(LoginContext.getAdminUserId()), "messages", List.of());
    }

    /** Sessions live in Redis — a restart keeps them and every instance sees them — newest 20 per account. */
    String createSession(Long userId) {
        String id = UUID.randomUUID().toString();
        String indexKey = sessionsKey(userId);
        // a list keeps the order sessions were created in, whichever instance created them
        Long count = redisTemplate.opsForList().rightPush(indexKey, id);
        for (long extra = count == null ? 0 : count - MAX_SESSIONS_PER_USER; extra > 0; extra--) {
            String oldest = redisTemplate.opsForList().leftPop(indexKey);
            if (oldest != null) {
                redisTemplate.delete(messagesKey(userId, oldest));
            }
        }
        redisTemplate.expire(indexKey, SESSION_TTL);
        return id;
    }

    public List<Map<String, Object>> listSessions() {
        return sessionIds(LoginContext.getAdminUserId()).stream().map(id -> Map.<String, Object> of("id", id)).toList();
    }

    List<String> sessionIds(Long userId) {
        List<String> ids = redisTemplate.opsForList().range(sessionsKey(userId), 0, -1);
        return ids == null ? List.of() : ids;
    }

    public List<Map<String, String>> messages(String sessionId) {
        return messages(LoginContext.getAdminUserId(), sessionId);
    }

    List<Map<String, String>> messages(Long userId, String sessionId) {
        requireSession(userId, sessionId);
        List<String> stored = redisTemplate.opsForList().range(messagesKey(userId, sessionId), 0, -1);
        List<Map<String, String>> history = new ArrayList<>();
        if (stored != null) {
            for (String message : stored) {
                JsonNode node = objectMapper.readTree(message);
                history.add(Map.of("role", node.path("role").asString(""), "content", node.path("content").asString("")));
            }
        }
        return history;
    }

    /** Appends one message and keeps the newest 100 of the session. */
    void append(Long userId, String sessionId, String role, String content) {
        requireSession(userId, sessionId);
        String key = messagesKey(userId, sessionId);
        redisTemplate.opsForList().rightPush(key, objectMapper.writeValueAsString(Map.of("role", role, "content", content)));
        redisTemplate.opsForList().trim(key, -MAX_MESSAGES_PER_SESSION, -1);
        redisTemplate.expire(key, SESSION_TTL);
        redisTemplate.expire(sessionsKey(userId), SESSION_TTL);
    }

    /** The session index is per account, so another account's session id is simply not found. */
    private void requireSession(Long userId, String sessionId) {
        if (redisTemplate.opsForList().indexOf(sessionsKey(userId), sessionId) == null) {
            throw new ChatAiException(ChatAiErrorCode.CHAT_SESSION_NOT_FOUND);
        }
    }

    private static String sessionsKey(Long userId) {
        return "chat:sessions:" + userId;
    }

    private static String messagesKey(Long userId, String sessionId) {
        return "chat:messages:" + userId + ":" + sessionId;
    }

    public void deleteSession(String sessionId) {
        Long userId = LoginContext.getAdminUserId();
        Long removed = redisTemplate.opsForList().remove(sessionsKey(userId), 1, sessionId);
        if (removed == null || removed == 0) {
            throw new ChatAiException(ChatAiErrorCode.CHAT_SESSION_NOT_FOUND);
        }
        redisTemplate.delete(messagesKey(userId, sessionId));
    }

    public SseEmitter stream(String sessionId, String content) {
        ArchForgeProperties.Llm llm = LlmClientFactory.requireConfigured(properties.getLlm());
        Long userId = LoginContext.getAdminUserId();
        List<Map<String, String>> history = new ArrayList<>(messages(userId, sessionId));
        history.add(Map.of("role", "user", "content", content));
        SseEmitter emitter = new SseEmitter(120_000L);
        LlmStreamClient.StreamHandle handle = new LlmStreamClient.StreamHandle();
        emitter.onCompletion(handle::close);
        emitter.onError(error -> handle.close());
        emitter.onTimeout(() -> {
            handle.close();
            emitter.completeWithError(new java.util.concurrent.TimeoutException("Chat stream timed out"));
        });
        // Login context stays on the request thread; the worker receives the authenticated user id.
        Thread.ofVirtual().start(() -> complete(emitter, llm, userId, sessionId, content, history, handle));
        return emitter;
    }

    void complete(SseEmitter emitter, ArchForgeProperties.Llm llm, Long userId, String sessionId,
            String content, List<Map<String, String>> history, LlmStreamClient.StreamHandle handle) {
        try {
            String reply = streamClient.stream(llm, history,
                    delta -> emitter.send(SseEmitter.event().name("delta").data(delta, MediaType.TEXT_PLAIN)), handle);
            if (handle.isCancelled())
                return;
            // Save one complete turn only; provider failure and cancellation leave no partial answer.
            requireSession(userId, sessionId);
            String key = messagesKey(userId, sessionId);
            redisTemplate.opsForList().rightPushAll(key, List.of(
                    objectMapper.writeValueAsString(Map.of("role", "user", "content", content)),
                    objectMapper.writeValueAsString(Map.of("role", "assistant", "content", reply))));
            redisTemplate.opsForList().trim(key, -MAX_MESSAGES_PER_SESSION, -1);
            redisTemplate.expire(key, SESSION_TTL);
            redisTemplate.expire(sessionsKey(userId), SESSION_TTL);
            emitter.send(SseEmitter.event().name("done").data("[DONE]"));
            emitter.complete();
        } catch (Exception error) {
            if (handle.isCancelled())
                return;
            if (error instanceof InterruptedException)
                Thread.currentThread().interrupt();
            log.error("[ChatAI] upstream stream failed: {}", error.getClass().getSimpleName());
            try {
                emitter.send(SseEmitter.event().name("error")
                        .data(ChatAiErrorCode.LLM_REQUEST_FAILED.getMsg(), MediaType.TEXT_PLAIN));
            } catch (Exception ignored) {
                // The browser can already be disconnected.
            }
            emitter.completeWithError(error);
        } finally {
            handle.close();
        }
    }
}
