package com.simform.otel.order.config;

import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.baggage.propagation.W3CBaggagePropagator;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.trace.propagation.W3CTraceContextPropagator;
import io.opentelemetry.context.propagation.ContextPropagators;
import io.opentelemetry.exporter.otlp.metrics.OtlpGrpcMetricExporter;
import io.opentelemetry.exporter.otlp.trace.OtlpGrpcSpanExporter;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.metrics.SdkMeterProvider;
import io.opentelemetry.sdk.metrics.export.PeriodicMetricReader;
import io.opentelemetry.sdk.resources.Resource;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.export.BatchSpanProcessor;
import io.opentelemetry.sdk.trace.samplers.Sampler;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import java.time.Duration;

/**
 * Optional, programmatic SDK wiring — the same {@link OpenTelemetry} bean the
 * {@code opentelemetry-spring-boot-starter} would build for you, expressed by hand.
 *
 * <p>Only active under the {@code manual-otel} Spring profile. The starter's own
 * {@code OpenTelemetry} bean is {@code @ConditionalOnMissingBean}, so it steps aside
 * when this bean is present. Use this path when you need fine-grained control:
 * combining samplers, custom resource detectors, or two exporters at once.
 *
 * <p>Activate with: {@code SPRING_PROFILES_ACTIVE=manual-otel mvn spring-boot:run}
 */
@Configuration
@Profile("manual-otel")
public class OpenTelemetryConfig {

    @Bean
    public OpenTelemetry openTelemetry(
            @Value("${otel.exporter.otlp.endpoint:http://localhost:4317}") String endpoint) {

        Resource resource = Resource.getDefault().merge(
                Resource.create(Attributes.of(
                        AttributeKey.stringKey("service.name"), "order-service",
                        AttributeKey.stringKey("service.namespace"), "simform",
                        AttributeKey.stringKey("service.version"), "1.0.0",
                        AttributeKey.stringKey("deployment.environment"), "local")));

        SdkTracerProvider tracerProvider = SdkTracerProvider.builder()
                .addSpanProcessor(BatchSpanProcessor.builder(
                                OtlpGrpcSpanExporter.builder()
                                        .setEndpoint(endpoint)
                                        .build())
                        .build())
                .setResource(resource)
                .setSampler(Sampler.parentBased(Sampler.alwaysOn()))
                .build();

        SdkMeterProvider meterProvider = SdkMeterProvider.builder()
                .registerMetricReader(
                        PeriodicMetricReader.builder(
                                        OtlpGrpcMetricExporter.builder()
                                                .setEndpoint(endpoint)
                                                .build())
                                .setInterval(Duration.ofSeconds(5))
                                .build())
                .setResource(resource)
                .build();

        return OpenTelemetrySdk.builder()
                .setTracerProvider(tracerProvider)
                .setMeterProvider(meterProvider)
                .setPropagators(ContextPropagators.create(
                        W3CTraceContextPropagator.getInstance()))
                .build();
    }
}
