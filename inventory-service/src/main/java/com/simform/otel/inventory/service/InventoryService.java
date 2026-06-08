package com.simform.otel.inventory.service;

import com.simform.otel.common.annotation.Traced;
import com.simform.otel.inventory.model.ReserveResponse;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.metrics.LongCounter;
import io.opentelemetry.api.metrics.Meter;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.StatusCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class InventoryService {

    private static final Logger log = LoggerFactory.getLogger(InventoryService.class);

    private final LongCounter reservationsTotal;

    public InventoryService(OpenTelemetry openTelemetry) {
        Meter meter = openTelemetry.getMeter("com.simform.otel.inventory");
        this.reservationsTotal = meter.counterBuilder("inventory.reservations")
                .setDescription("Total number of inventory reservation attempts")
                .setUnit("1")
                .build();
    }

    @Traced("InventoryService.reserve")
    public ReserveResponse reserve(String sku, int quantity) {
        Span span = Span.current();
        span.setAttribute("inventory.sku", sku);
        span.setAttribute("inventory.quantity", quantity);

        log.info("Checking inventory: sku={} qty={}", sku, quantity);

        // Demo rule: SKUs starting with "OOS-" are out of stock.
        boolean reserved = !sku.startsWith("OOS-");
        span.setAttribute("inventory.reserved", reserved);

        if (!reserved) {
            // Out-of-stock is a business outcome, not an exception. The method owns
            // the meaning of the result, so it sets the span status explicitly.
            span.addEvent("out-of-stock");
            span.setStatus(StatusCode.ERROR, "Out of stock");
            log.warn("Out of stock: sku={} qty={}", sku, quantity);
        } else {
            span.addEvent("reserved");
            log.info("Inventory reserved: sku={} qty={}", sku, quantity);
        }

        reservationsTotal.add(1, Attributes.of(
                AttributeKey.stringKey("inventory.sku"), sku,
                AttributeKey.booleanKey("inventory.reserved"), reserved));

        return new ReserveResponse(sku, quantity, reserved);
    }
}
