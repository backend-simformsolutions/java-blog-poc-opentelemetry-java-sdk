package com.simform.otel.order.controller;

import com.simform.otel.order.model.OrderRequest;
import com.simform.otel.order.model.OrderResponse;
import com.simform.otel.order.service.OrderService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST entry point. The HTTP server span ({@code POST /api/orders}) is created
 * automatically by the OTel Spring Boot starter — no tracing code lives here.
 */
@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private static final Logger log = LoggerFactory.getLogger(OrderController.class);

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @PostMapping
    public ResponseEntity<OrderResponse> createOrder(@RequestBody OrderRequest request) {
        log.info("Received createOrder request: sku={} qty={}", request.sku(), request.quantity());
        OrderResponse response = orderService.createOrder(request);
        log.info("createOrder completed: orderId={} status={}", response.orderId(), response.status());
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{id}")
    public ResponseEntity<OrderResponse> getOrder(@PathVariable String id) {
        log.info("Received getOrder request: id={}", id);
        return ResponseEntity.ok(orderService.findOrder(id));
    }
}
