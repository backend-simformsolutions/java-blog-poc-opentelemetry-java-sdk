package com.simform.otel.order.service;

import com.simform.otel.common.annotation.Traced;
import com.simform.otel.order.model.OrderRequest;
import com.simform.otel.order.model.OrderResponse;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.metrics.DoubleHistogram;
import io.opentelemetry.api.metrics.LongCounter;
import io.opentelemetry.api.metrics.Meter;
import io.opentelemetry.api.trace.Span;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    private final InventoryClient inventoryClient;
    private final LongCounter ordersCreated;
    private final DoubleHistogram processingDuration;

    public OrderService(InventoryClient inventoryClient, OpenTelemetry openTelemetry) {
        this.inventoryClient = inventoryClient;
        // Custom metrics carry business-specific names, so they are built here in the
        // service from the same injected OpenTelemetry bean the aspect uses.
        Meter meter = openTelemetry.getMeter("com.simform.otel.order");
        this.ordersCreated = meter.counterBuilder("orders.created")
                .setDescription("Total number of orders created")
                .setUnit("1")
                .build();
        this.processingDuration = meter.histogramBuilder("orders.processing.duration")
                .setDescription("Order processing duration")
                .setUnit("ms")
                .build();
    }

    @Traced("OrderService.createOrder")
    public OrderResponse createOrder(OrderRequest request) {
        long start = System.currentTimeMillis();

        // The aspect already started this span and made it current — we just enrich it.
        Span span = Span.current();
        span.setAttribute("order.sku", request.sku());
        span.setAttribute("order.quantity", request.quantity());

        log.info("Processing createOrder: sku={} qty={}", request.sku(), request.quantity());
        span.addEvent("reserving-inventory");

        log.info("Calling inventory-service to reserve: sku={} qty={}", request.sku(), request.quantity());
        boolean reserved = inventoryClient.reserve(request.sku(), request.quantity());

        if (!reserved) {
            log.warn("Inventory reservation failed - out of stock: sku={}", request.sku());
            throw new IllegalStateException("Out of stock: " + request.sku());
        }

        String orderId = UUID.randomUUID().toString();
        span.setAttribute("order.id", orderId);
        span.addEvent("order-persisted");

        long durationMs = System.currentTimeMillis() - start;
        ordersCreated.add(1, Attributes.of(AttributeKey.stringKey("order.sku"), request.sku()));
        processingDuration.record(durationMs, Attributes.of(AttributeKey.stringKey("order.sku"), request.sku()));

        log.info("Order persisted: orderId={} sku={} qty={} durationMs={}",
                orderId, request.sku(), request.quantity(), durationMs);
        return new OrderResponse(orderId, request.sku(), request.quantity(), "CREATED");
    }

    @Traced("OrderService.findOrder")
    public OrderResponse findOrder(String id) {
        Span.current().setAttribute("order.id", id);
        log.info("Looking up order: id={}", id);
        return new OrderResponse(id, "SKU-DEMO", 1, "CREATED");
    }
}
