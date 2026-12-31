package com.lesofn.archforge.server.admin.service.chat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lesofn.archforge.infrastructure.config.ArchForgeProperties;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class LlmStreamClientTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "openai", "anthropic"
    })
    void deliversFirstDeltaBeforeProviderCompletesAndUsesStreamingRequest(String provider) throws Exception {
        CountDownLatch finish = new CountDownLatch(1);
        BlockingQueue<String> deltas = new LinkedBlockingQueue<>();
        AtomicReference<String> request = new AtomicReference<>("");
        boolean anthropic = "anthropic".equals(provider);
        try (Fixture fixture = new Fixture(exchange -> {
            request.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            exchange.getResponseHeaders().set("Content-Type", "text/event-stream");
            exchange.sendResponseHeaders(200, 0);
            try (exchange) {
                exchange.getResponseBody().write(delta(anthropic, "Hello ").getBytes(StandardCharsets.UTF_8));
                exchange.getResponseBody().flush();
                try {
                    if (!finish.await(10, TimeUnit.SECONDS))
                        throw new IOException("Test completion was not released");
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                    throw new IOException(error);
                }
                exchange.getResponseBody().write((delta(anthropic, "world") + done(anthropic)).getBytes(
                        StandardCharsets.UTF_8));
            }
        }); LlmStreamClient.StreamHandle handle = new LlmStreamClient.StreamHandle()) {
            CompletableFuture<String> reply = async(fixture, provider, deltas, handle);
            try {
                assertEquals("Hello ", deltas.poll(5, TimeUnit.SECONDS));
                assertFalse(reply.isDone(), "The first delta must arrive while the provider is still open");
                assertTrue(java.util.Objects.requireNonNull(request.get()).contains("\"stream\":true"));
                finish.countDown();
                assertEquals("Hello world", reply.get(5, TimeUnit.SECONDS));
                assertEquals("world", deltas.poll(1, TimeUnit.SECONDS));
            } finally {
                finish.countDown();
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "truncated", "malformed", "error", "http", "content-type", "empty"
    })
    void failedOrTruncatedResponseDoesNotReturnACompletedAnswer(String failure) throws Exception {
        try (Fixture fixture = new Fixture(exchange -> {
            exchange.getResponseHeaders().set("Content-Type", "content-type".equals(failure)
                    ? "application/json"
                    : "text/event-stream");
            exchange.sendResponseHeaders("http".equals(failure) ? 503 : 200, 0);
            String body = switch (failure) {
                case "malformed" -> "data: {broken\n\n";
                case "error" -> "event: error\ndata: {\"error\":{\"message\":\"private upstream details\"}}\n\n";
                case "empty" -> done(false);
                default -> delta(false, "partial");
            };
            try (exchange) {
                exchange.getResponseBody().write(body.getBytes(StandardCharsets.UTF_8));
            }
        }); LlmStreamClient.StreamHandle handle = new LlmStreamClient.StreamHandle()) {
            assertThrows(Exception.class, () -> new LlmStreamClient().stream(fixture.config("openai"),
                    List.of(Map.of("role", "user", "content", "hello")), text -> {
                    }, handle));
        }
    }

    @Test
    void cancellationClosesAnOpenProviderBodyAndStopsTheReader() throws Exception {
        CountDownLatch finish = new CountDownLatch(1);
        BlockingQueue<String> deltas = new LinkedBlockingQueue<>();
        try (Fixture fixture = new Fixture(exchange -> {
            exchange.getResponseHeaders().set("Content-Type", "text/event-stream");
            exchange.sendResponseHeaders(200, 0);
            try (exchange) {
                exchange.getResponseBody().write(delta(false, "first").getBytes(StandardCharsets.UTF_8));
                exchange.getResponseBody().flush();
                try {
                    finish.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                }
            }
        }); LlmStreamClient.StreamHandle handle = new LlmStreamClient.StreamHandle()) {
            CompletableFuture<String> reply = async(fixture, "openai", deltas, handle);
            try {
                assertEquals("first", deltas.poll(5, TimeUnit.SECONDS));
                handle.close();
                assertThrows(java.util.concurrent.ExecutionException.class, () -> reply.get(5, TimeUnit.SECONDS));
                assertTrue(handle.isCancelled());
                assertTrue(deltas.isEmpty());
            } finally {
                finish.countDown();
            }
        }
    }

    @Test
    void cancellationBeforeResponseHeadersStopsThePendingRequest() throws Exception {
        CountDownLatch arrived = new CountDownLatch(1);
        CountDownLatch finish = new CountDownLatch(1);
        try (Fixture fixture = new Fixture(exchange -> {
            arrived.countDown();
            try (exchange) {
                try {
                    finish.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                }
            }
        }); LlmStreamClient.StreamHandle handle = new LlmStreamClient.StreamHandle()) {
            CompletableFuture<String> reply = async(fixture, "openai", new LinkedBlockingQueue<>(), handle);
            try {
                assertTrue(arrived.await(5, TimeUnit.SECONDS));
                handle.close();
                assertThrows(java.util.concurrent.ExecutionException.class, () -> reply.get(5, TimeUnit.SECONDS));
            } finally {
                finish.countDown();
            }
        }
    }

    private static CompletableFuture<String> async(Fixture fixture, String provider, BlockingQueue<String> deltas,
            LlmStreamClient.StreamHandle handle) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return new LlmStreamClient().stream(fixture.config(provider),
                        List.of(Map.of("role", "user", "content", "hello")), deltas::add, handle);
            } catch (Exception error) {
                throw new CompletionException(error);
            }
        }, fixture.workers);
    }

    static String delta(boolean anthropic, String text) {
        return anthropic
                ? "event: content_block_delta\ndata: {\"type\":\"content_block_delta\",\"delta\":{\"type\":\"text_delta\",\"text\":\"" +
                        text + "\"}}\n\n"
                : "data: {\"choices\":[{\"delta\":{\"content\":\"" + text + "\"}}]}\n\n";
    }

    static String done(boolean anthropic) {
        return anthropic ? "event: message_stop\ndata: {\"type\":\"message_stop\"}\n\n" : "data: [DONE]\n\n";
    }

    static final class Fixture implements AutoCloseable {
        private final HttpServer server;
        private final ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();

        Fixture(HttpHandler handler) throws IOException {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getByAddress(new byte[] {
                    127, 0, 0, 1
            }), 0), 0);
            server.createContext("/", handler);
            server.setExecutor(workers);
            server.start();
        }

        ArchForgeProperties.Llm config(String provider) {
            ArchForgeProperties.Llm config = new ArchForgeProperties.Llm();
            config.setProvider(provider);
            config.setApiKey("test-provider");
            config.setModel("test-model");
            config.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/v1");
            return config;
        }

        @Override
        public void close() {
            server.stop(0);
            workers.shutdownNow();
            workers.close();
        }
    }
}
