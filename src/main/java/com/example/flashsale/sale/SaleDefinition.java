package com.example.flashsale.sale;

import java.time.Instant;
import java.util.List;

public record SaleDefinition(
    String saleId,
    Instant startsAt,
    Instant endsAt,
    List<SkuDefinition> skus
) {
}
