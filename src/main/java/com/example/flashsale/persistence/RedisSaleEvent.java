package com.example.flashsale.persistence;

import java.util.Map;

public record RedisSaleEvent(
    String eventId,
    String eventType,
    String saleId,
    String skuId,
    String orderId,
    String userId,
    String tokenId,
    String paymentId,
    long occurredAtEpochMillis,
    Long expiresAtEpochMillis
) {

    public static RedisSaleEvent from(String eventId, Map<Object, Object> value) {
        return new RedisSaleEvent(
            eventId,
            required(value, "type"),
            required(value, "saleId"),
            required(value, "skuId"),
            required(value, "orderId"),
            required(value, "userId"),
            optional(value, "tokenId"),
            optional(value, "paymentId"),
            Long.parseLong(required(value, "occurredAtEpochMillis")),
            optionalLong(value, "expiresAtEpochMillis")
        );
    }

    private static String required(Map<Object, Object> value, String field) {
        String result = optional(value, field);
        if (result == null) {
            throw new IllegalStateException("Missing Redis Stream field: " + field);
        }
        return result;
    }

    private static String optional(Map<Object, Object> value, String field) {
        Object result = value.get(field);
        return result == null ? null : result.toString();
    }

    private static Long optionalLong(Map<Object, Object> value, String field) {
        String result = optional(value, field);
        return result == null ? null : Long.parseLong(result);
    }
}
