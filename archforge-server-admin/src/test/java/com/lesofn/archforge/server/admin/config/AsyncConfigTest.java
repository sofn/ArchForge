package com.lesofn.archforge.server.admin.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.opentelemetry.context.Context;
import io.opentelemetry.context.ContextKey;
import io.opentelemetry.context.Scope;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.core.task.TaskDecorator;

class AsyncConfigTest {

    @Test
    void taskDecoratorPropagatesMdcAndOtelContextAndRestoresWorkerState() throws Exception {
        ContextKey<String> key = ContextKey.named("test-key");
        TaskDecorator decorator = AsyncConfig.contextPropagatingDecorator();
        AtomicReference<String> observedMdc = new AtomicReference<>();
        AtomicReference<String> observedOtel = new AtomicReference<>();

        Runnable decorated;
        MDC.put("requestId", "req-123");
        try (Scope ignored = Context.current().with(key, "trace-abc").makeCurrent()) {
            decorated = decorator.decorate(() -> {
                observedMdc.set(MDC.get("requestId"));
                observedOtel.set(Context.current().get(key));
            });
        } finally {
            MDC.clear();
        }

        Thread worker = new Thread(decorated);
        worker.start();
        worker.join();

        assertEquals("req-123", observedMdc.get());
        assertEquals("trace-abc", observedOtel.get());
        assertNull(MDC.get("requestId"));
    }
}
