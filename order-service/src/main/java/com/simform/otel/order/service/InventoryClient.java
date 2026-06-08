package com.simform.otel.order.service;

import com.simform.otel.common.annotation.Traced;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.propagation.TextMapPropagator;
import io.opentelemetry.context.propagation.TextMapSetter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Map;

/**
 * HTTP client for inventory-service.
 *
 * <p>This class carries the whole point of the demo: <b>trace context propagation</b>.
 * Every outbound request is intercepted and the active trace context is written into
 * the request headers as the W3C {@code traceparent} header, using the OpenTelemetry
 * {@link TextMapPropagator}. inventory-service reads that header on the receiving end
 * (its server instrumentation extracts it automatically) and continues the <b>same</b>
 * trace — same {@code trace_id}, child spans — instead of starting a brand new one.
 *
 * <p>Doing the injection explicitly here makes propagation deterministic: it does not
 * depend on whether a given HTTP client happens to be auto-instrumented.
 */
@Component
public class InventoryClient {

    /** Tells the propagator how to write a key/value into Spring's HttpHeaders. */
    private static final TextMapSetter<HttpHeaders> SETTER = HttpHeaders::set;

    private final RestClient restClient;
    private final TextMapPropagator propagator;

    public InventoryClient(@Value("${inventory.base-url}") String baseUrl,
                           OpenTelemetry openTelemetry) {
        this.propagator = openTelemetry.getPropagators().getTextMapPropagator();
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                // Inject the current trace context into every outgoing request.
                .requestInterceptor((request, body, execution) -> {
                    propagator.inject(Context.current(), request.getHeaders(), SETTER);
                    return execution.execute(request, body);
                })
                .build();
    }

    @Traced(value = "InventoryClient.reserve", kind = SpanKind.CLIENT)
    public boolean reserve(String sku, int quantity) {
        Map<?, ?> response = restClient.post()
                .uri("/api/inventory/reserve")
                .body(Map.of("sku", sku, "quantity", quantity))
                .retrieve()
                .body(Map.class);
        return response != null && Boolean.TRUE.equals(response.get("reserved"));
    }
}
