package com.example.flashsale.sale;

import java.time.Instant;

public record SaleSkuDetailsResponse(
    String skuId,
    String title,
    long priceCents,
    long originalPriceCents,
    Instant startsAt,
    Instant endsAt,
    String status,
    long remainingStock,
    String remainingStockDisplay
) {
}
