package com.example.flashsale.sale;

import java.time.Instant;

public record OrderStatusResponse(
    String orderId,
    String saleId,
    String skuId,
    String userId,
    String status,
    Instant createdAt,
    Instant updatedAt,
    Instant expiresAt,
    String paymentId
) {
}
