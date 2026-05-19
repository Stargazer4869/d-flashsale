package com.example.flashsale.payment;

import jakarta.validation.constraints.NotBlank;

public record PaymentCallbackRequest(
    @NotBlank String saleId,
    @NotBlank String orderId,
    @NotBlank String paymentId
) {
}
