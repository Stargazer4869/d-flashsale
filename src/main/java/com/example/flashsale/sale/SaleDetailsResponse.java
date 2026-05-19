package com.example.flashsale.sale;

import java.time.Instant;
import java.util.List;

public record SaleDetailsResponse(
    String saleId,
    Instant startsAt,
    Instant endsAt,
    Instant serverTime,
    String status,
    List<SaleSkuDetailsResponse> skus
) {
}
