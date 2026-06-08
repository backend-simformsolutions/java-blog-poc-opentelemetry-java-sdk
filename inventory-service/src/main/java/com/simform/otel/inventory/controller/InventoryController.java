package com.simform.otel.inventory.controller;

import com.simform.otel.inventory.model.ReserveRequest;
import com.simform.otel.inventory.model.ReserveResponse;
import com.simform.otel.inventory.service.InventoryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The server span ({@code POST /api/inventory/reserve}) is created by the OTel
 * starter, which extracts the incoming {@code traceparent} header so this span
 * becomes a child of the order-service trace — same trace_id, no code required.
 */
@RestController
@RequestMapping("/api/inventory")
public class InventoryController {

    private static final Logger log = LoggerFactory.getLogger(InventoryController.class);

    private final InventoryService inventoryService;

    public InventoryController(InventoryService inventoryService) {
        this.inventoryService = inventoryService;
    }

    @PostMapping("/reserve")
    public ResponseEntity<ReserveResponse> reserve(@RequestBody ReserveRequest request) {
        log.info("Received reserve request: sku={} qty={}", request.sku(), request.quantity());
        ReserveResponse response = inventoryService.reserve(request.sku(), request.quantity());
        log.info("Reserve completed: sku={} reserved={}", response.sku(), response.reserved());
        return ResponseEntity.ok(response);
    }
}
