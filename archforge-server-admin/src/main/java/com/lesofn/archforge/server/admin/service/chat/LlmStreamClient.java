package com.lesofn.archforge.server.admin.service.chat;

import com.lesofn.archforge.common.utils.jackson.JsonUtil;
import com.lesofn.archforge.infrastructure.config.ArchForgeProperties;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Consumes provider SSE without buffering the HTTP response before emitting deltas. */
final class LlmStreamClient {

    private final HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final ObjectMapper objectMapper = JsonUtil.getObjectMapper();

    @FunctionalInterface
    interface DeltaSink {
        void send(String text) throws IOException;
    }

    /** Close both a pending request and an open body when the browser disconnects. */
    static final class StreamHandle implements AutoCloseable {
        private boolean cancelled;
        private @Nullable CompletableFuture<HttpResponse<InputStream>> request;
        private @Nullable InputStream body;

        synchronized boolean isCancelled() { return cancelled; }

        synchronized void attach(CompletableFuture<HttpResponse<InputStream>> pending) {
            request = pending;
            if (cancelled)
                pending.cancel(true);
        }

        synchronized void attach(InputStream input) throws IOException {
            body = input;
            if (cancelled)
                input.close();
        }

        @Override
        public synchronized void close() {
            cancelled = true;
            if (request != null)
                request.cancel(true);
            if (body != null) {
                try {
                    body.close();
                } catch (IOException ignored) {
                    // The connection can already be closed by the provider or HTTP client.
                }
            }
        }
    }

    String stream(ArchForgeProperties.Llm llm, List<Map<String, String>> history,
            DeltaSink sink, StreamHandle handle) throws Exception {
        String provider = llm.getProvider() == null ? "openai" : llm.getProvider().toLowerCase(Locale.ROOT);
        boolean anthropic = "anthropic".equals(provider);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("model", llm.getModel());
        payload.put("messages", history);
        payload.put("stream", true);
        if (anthropic)
            payload.put("max_tokens", 1024);
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(LlmClientFactory.chatUrl(llm)))
                .timeout(Duration.ofSeconds(60))
                .header("Content-Type", "application/json")
                .header("Accept", "text/event-stream")
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload), StandardCharsets.UTF_8));
        if (anthropic) {
            builder.header("x-api-key", llm.getApiKey());
            builder.header("anthropic-version", llm.getAnthropicVersion());
        } else {
            builder.header("Authorization", "Bearer " + llm.getApiKey());
        }
        CompletableFuture<HttpResponse<InputStream>> pending = httpClient.sendAsync(builder.build(),
                HttpResponse.BodyHandlers.ofInputStream());
        handle.attach(pending);
        HttpResponse<InputStream> response = pending.get();
        try (InputStream input = response.body();
                BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
            handle.attach(input);
            if (response.statusCode() != 200 || !response.headers().firstValue("Content-Type")
                    .orElse("").toLowerCase(Locale.ROOT).startsWith("text/event-stream")) {
                throw new ChatAiException(ChatAiErrorCode.LLM_REQUEST_FAILED);
            }
            String event = "";
            StringBuilder data = new StringBuilder();
            StringBuilder reply = new StringBuilder();
            @Nullable
            String line;
            while (!handle.isCancelled() && (line = reader.readLine()) != null) {
                if (line.isEmpty()) {
                    if (frame(event, data.toString(), anthropic, reply, sink)) {
                        if (reply.isEmpty())
                            throw new ChatAiException(ChatAiErrorCode.LLM_REQUEST_FAILED);
                        return reply.toString();
                    }
                    event = "";
                    data.setLength(0);
                } else if (line.startsWith("event:")) {
                    event = field(line.substring(6));
                } else if (line.startsWith("data:")) {
                    if (!data.isEmpty())
                        data.append('\n');
                    data.append(field(line.substring(5)));
                }
            }
            // A disconnected or truncated provider response must not become a successful saved answer.
            throw new ChatAiException(ChatAiErrorCode.LLM_REQUEST_FAILED);
        }
    }

    private boolean frame(String event, String data, boolean anthropic, StringBuilder reply, DeltaSink sink)
            throws IOException {
        if ("error".equals(event))
            throw new ChatAiException(ChatAiErrorCode.LLM_REQUEST_FAILED);
        if (data.isEmpty())
            return false;
        if (!anthropic && "[DONE]".equals(data))
            return true;
        JsonNode root = objectMapper.readTree(data);
        if (root.has("error") || "error".equals(root.path("type").asString(""))) {
            throw new ChatAiException(ChatAiErrorCode.LLM_REQUEST_FAILED);
        }
        if (anthropic && "message_stop".equals(root.path("type").asString("")))
            return true;
        String delta = anthropic
                ? "content_block_delta".equals(root.path("type").asString(""))
                        ? root.path("delta").path("text").asString("")
                        : ""
                : root.path("choices").path(0).path("delta").path("content").asString("");
        if (!delta.isEmpty()) {
            sink.send(delta);
            reply.append(delta);
        }
        return false;
    }

    private static String field(String value) {
        return value.startsWith(" ") ? value.substring(1) : value;
    }
}
