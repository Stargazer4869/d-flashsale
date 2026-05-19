package com.example.flashsale.sale;

import jakarta.validation.constraints.NotBlank;

public record PurchaseAttemptRequest(
    @NotBlank String userId,
    String idempotencyKey
) {
}
