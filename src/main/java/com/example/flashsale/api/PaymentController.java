package com.example.flashsale.api;

import com.example.flashsale.payment.PaymentCallbackRequest;
import com.example.flashsale.payment.PaymentCallbackResponse;
import com.example.flashsale.payment.PaymentService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping("/payments/callback")
    public ResponseEntity<PaymentCallbackResponse> paymentCallback(
        @Valid @RequestBody PaymentCallbackRequest request
    ) {
        PaymentCallbackResponse response = paymentService.handleCallback(request);
        return ResponseEntity.status(response.accepted() ? HttpStatus.OK : HttpStatus.CONFLICT)
            .body(response);
    }
}
