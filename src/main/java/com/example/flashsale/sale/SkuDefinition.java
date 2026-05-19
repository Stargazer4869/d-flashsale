package com.example.flashsale.sale;

public record SkuDefinition(
    String skuId,
    String title,
    long priceCents,
    long originalPriceCents,
    int stockQuantity
) {
}
