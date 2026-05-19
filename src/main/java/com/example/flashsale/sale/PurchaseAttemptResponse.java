package com.example.flashsale.sale;

import java.time.Instant;

public record PurchaseAttemptResponse(
    String orderId,
    String status,
    Instant expiresAt,
    String message
) {
}
