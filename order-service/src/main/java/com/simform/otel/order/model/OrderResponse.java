package com.simform.otel.order.model;

public record OrderResponse(String orderId, String sku, int quantity, String status) {
}
