package com.simform.otel.inventory.model;

public record ReserveResponse(String sku, int quantity, boolean reserved) {
}
