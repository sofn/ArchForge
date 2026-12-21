package com.lesofn.archforge.starter.trace;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.observation.ObservationRegistry;
import io.micrometer.tracing.Tracer;
import io.opentelemetry.api.OpenTelemetry;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class TracingAutoConfigurationUnitTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(TracingAutoConfiguration.class));

    @Test
    void respectsManagementTracingEnabledFalse() {
        contextRunner
                .withPropertyValues("management.tracing.enabled=false")
                .run(context -> {
                    assertThat(context).doesNotHaveBean(OpenTelemetry.class);
                    assertThat(context).doesNotHaveBean(Tracer.class);
                });
    }

    @Test
    void wiresRegistrarWithCustomNonOtelTracerBean() {
        contextRunner
                .withBean(ObservationRegistry.class, ObservationRegistry::create)
                .withBean(Tracer.class, () -> Tracer.NOOP)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasBean("tracingObservationHandlerRegistrar");
                    OpenTelemetry otel = context.getBean(OpenTelemetry.class);
                    assertThat(otel.getPropagators().getTextMapPropagator().fields()).contains("traceparent");
                });
    }
}
