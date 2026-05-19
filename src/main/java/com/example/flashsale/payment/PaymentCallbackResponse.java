package com.example.flashsale.payment;

public record PaymentCallbackResponse(
    String orderId,
    String status,
    boolean accepted,
    boolean refundRequired,
    String message
) {
}
