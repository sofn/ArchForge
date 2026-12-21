package com.lesofn.archforge.starter.trace;

import io.micrometer.observation.ObservationRegistry;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.handler.DefaultTracingObservationHandler;
import io.micrometer.tracing.otel.bridge.OtelBaggageManager;
import io.micrometer.tracing.otel.bridge.OtelCurrentTraceContext;
import io.micrometer.tracing.otel.bridge.OtelTracer;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.trace.propagation.W3CTraceContextPropagator;
import io.opentelemetry.context.propagation.ContextPropagators;
import io.opentelemetry.exporter.otlp.http.trace.OtlpHttpSpanExporter;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.resources.Resource;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.export.BatchSpanProcessor;
import io.opentelemetry.sdk.trace.samplers.Sampler;
import java.util.List;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.micrometer.observation.autoconfigure.ObservationAutoConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * Manual OpenTelemetry + Micrometer Tracing bridge configuration for Spring Boot 4.x
 * environments that do not auto-configure an OTLP tracer.
 */
@AutoConfiguration(after = ObservationAutoConfiguration.class)
@ConditionalOnProperty(prefix = "management.tracing", name = "enabled", havingValue = "true", matchIfMissing = true)
public class TracingAutoConfiguration {

    private static final String DEFAULT_ENDPOINT = "http://localhost:4318/v1/traces";
    private static final String SERVICE_NAME = "ArchForge";

    @Bean(destroyMethod = "close")
    @ConditionalOnMissingBean(OpenTelemetry.class)
    public OpenTelemetrySdk openTelemetry(
            @Value("${management.tracing.otlp.endpoint:${OTEL_EXPORTER_OTLP_ENDPOINT:" + DEFAULT_ENDPOINT +
                    "}}") String endpoint,
            @Value("${management.tracing.sampling.probability:${SAMPLING_PROBABILITY:0.1}}") double probability,
            @Value("${spring.application.name:" + SERVICE_NAME + "}") String serviceName) {
        OtlpHttpSpanExporter spanExporter = OtlpHttpSpanExporter.builder().setEndpoint(endpoint).build();
        BatchSpanProcessor spanProcessor = BatchSpanProcessor.builder(spanExporter).build();
        Resource resource = Resource.getDefault()
                .merge(Resource.create(Attributes.of(AttributeKey.stringKey("service.name"), serviceName)));
        SdkTracerProvider tracerProvider = SdkTracerProvider.builder()
                .addSpanProcessor(spanProcessor)
                .setSampler(Sampler.traceIdRatioBased(probability))
                .setResource(resource)
                .build();
        return OpenTelemetrySdk.builder()
                .setTracerProvider(tracerProvider)
                .setPropagators(ContextPropagators.create(W3CTraceContextPropagator.getInstance()))
                .build();
    }

    @Bean
    @ConditionalOnMissingBean(Tracer.class)
    public OtelTracer otelTracer(OpenTelemetry openTelemetry) {
        io.opentelemetry.api.trace.Tracer tracer = openTelemetry.getTracer(SERVICE_NAME);
        OtelCurrentTraceContext traceContext = new OtelCurrentTraceContext();
        OtelBaggageManager baggageManager = new OtelBaggageManager(traceContext, List.of(), List.of());
        return new OtelTracer(tracer, traceContext, event -> {
        }, baggageManager);
    }

    @Bean
    @ConditionalOnBean({
            ObservationRegistry.class, Tracer.class
    })
    public SmartInitializingSingleton tracingObservationHandlerRegistrar(ObservationRegistry observationRegistry,
            Tracer tracer) {
        return () -> {
            DefaultTracingObservationHandler handler = new DefaultTracingObservationHandler(tracer);
            observationRegistry.observationConfig().observationHandler(handler);
        };
    }
}
