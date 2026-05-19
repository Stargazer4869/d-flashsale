package com.example.flashsale.api;

import com.example.flashsale.sale.FlashSaleService;
import com.example.flashsale.sale.OrderStatusResponse;
import com.example.flashsale.sale.PurchaseAttemptRequest;
import com.example.flashsale.sale.PurchaseAttemptResponse;
import com.example.flashsale.sale.SaleDetailsResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class FlashSaleController {

    private final FlashSaleService flashSaleService;

    public FlashSaleController(FlashSaleService flashSaleService) {
        this.flashSaleService = flashSaleService;
    }

    @GetMapping("/sales/{saleId}")
    public SaleDetailsResponse getSale(@PathVariable String saleId) {
        return flashSaleService.getSale(saleId);
    }

    @PostMapping("/sales/{saleId}/skus/{skuId}/purchase-attempts")
    public ResponseEntity<PurchaseAttemptResponse> purchase(
        @PathVariable String saleId,
        @PathVariable String skuId,
        @Valid @RequestBody PurchaseAttemptRequest request
    ) {
        PurchaseAttemptResponse response = flashSaleService.purchase(saleId, skuId, request);
        HttpStatus status = switch (response.status()) {
            case "RESERVED" -> HttpStatus.CREATED;
            case "DUPLICATE" -> HttpStatus.OK;
            case "SOLD_OUT", "SALE_NOT_STARTED", "SALE_ENDED", "SALE_NOT_ACTIVE" -> HttpStatus.CONFLICT;
            default -> HttpStatus.OK;
        };
        return ResponseEntity.status(status).body(response);
    }

    @GetMapping("/orders/{orderId}")
    public OrderStatusResponse getOrder(@PathVariable String orderId) {
        return flashSaleService.getOrder(orderId);
    }
}
