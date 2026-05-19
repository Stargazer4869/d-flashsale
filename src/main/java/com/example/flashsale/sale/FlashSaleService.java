package com.example.flashsale.sale;

import com.example.flashsale.api.NotFoundException;
import com.example.flashsale.config.FlashSaleProperties;
import com.example.flashsale.order.OrderIdCodec;
import com.example.flashsale.redis.RedisKeyFactory;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
public class FlashSaleService {

    private final StringRedisTemplate redis;
    private final RedisKeyFactory keys;
    private final OrderIdCodec orderIdCodec;
    private final FlashSaleProperties properties;
    private final Clock clock;
    private final DefaultRedisScript<List> purchaseAttemptScript;

    public FlashSaleService(
        StringRedisTemplate redis,
        RedisKeyFactory keys,
        OrderIdCodec orderIdCodec,
        FlashSaleProperties properties,
        Clock clock,
        DefaultRedisScript<List> purchaseAttemptScript
    ) {
        this.redis = redis;
        this.keys = keys;
        this.orderIdCodec = orderIdCodec;
        this.properties = properties;
        this.clock = clock;
        this.purchaseAttemptScript = purchaseAttemptScript;
    }

    public SaleDetailsResponse getSale(String saleId) {
        Map<Object, Object> saleMeta = redis.opsForHash().entries(keys.saleMeta(saleId));
        if (saleMeta.isEmpty()) {
            throw new NotFoundException("Sale not found: " + saleId);
        }
        Instant now = Instant.now(clock);
        Set<String> skuIds = redis.opsForSet().members(keys.saleSkus(saleId));
        List<SaleSkuDetailsResponse> skus = new ArrayList<>();
        if (skuIds != null) {
            skuIds.stream()
                .sorted(Comparator.naturalOrder())
                .map(skuId -> skuDetails(saleId, skuId))
                .forEach(skus::add);
        }
        return new SaleDetailsResponse(
            required(saleMeta, "saleId"),
            Instant.ofEpochMilli(parseLong(saleMeta, "startsAtEpochMillis")),
            Instant.ofEpochMilli(parseLong(saleMeta, "endsAtEpochMillis")),
            now,
            required(saleMeta, "status"),
            skus
        );
    }

    public PurchaseAttemptResponse purchase(String saleId, String skuId, PurchaseAttemptRequest request) {
        if (!StringUtils.hasText(request.userId())) {
            throw new IllegalArgumentException("userId is required");
        }

        String orderId = orderIdCodec.newOrderId(saleId, skuId);
        long nowMillis = Instant.now(clock).toEpochMilli();
        List<?> result = redis.execute(
            purchaseAttemptScript,
            List.of(
                keys.skuMeta(saleId, skuId),
                keys.stock(saleId, skuId),
                keys.user(saleId, skuId, request.userId()),
                keys.order(saleId, skuId, orderId),
                keys.orders(saleId, skuId),
                keys.timeouts(saleId, skuId),
                keys.events(saleId, skuId)
            ),
            saleId,
            skuId,
            request.userId(),
            orderId,
            Long.toString(nowMillis),
            Long.toString(properties.getReservationTtl().toMillis())
        );

        String code = value(result, 0);
        return switch (code) {
            case "RESERVED" -> new PurchaseAttemptResponse(
                value(result, 1),
                "RESERVED",
                Instant.ofEpochMilli(Long.parseLong(value(result, 3))),
                "Order reserved. Complete payment before the reservation expires."
            );
            case "DUPLICATE" -> duplicatePurchase(saleId, skuId, value(result, 1));
            case "SOLD_OUT" -> new PurchaseAttemptResponse(null, "SOLD_OUT", null, "Sale stock is sold out.");
            case "SKU_NOT_FOUND" -> throw new NotFoundException("SKU not found for sale: " + saleId + "/" + skuId);
            case "SALE_NOT_STARTED" -> new PurchaseAttemptResponse(null, "SALE_NOT_STARTED", null, "Sale has not started.");
            case "SALE_ENDED" -> new PurchaseAttemptResponse(null, "SALE_ENDED", null, "Sale has ended.");
            case "SALE_NOT_ACTIVE" -> new PurchaseAttemptResponse(null, "SALE_NOT_ACTIVE", null, "Sale is not active.");
            default -> throw new IllegalStateException("Unexpected purchase script result: " + code);
        };
    }

    public OrderStatusResponse getOrder(String orderId) {
        String saleId = orderIdCodec.saleIdFromOrderId(orderId);
        String skuId = orderIdCodec.skuIdFromOrderId(orderId);
        Map<Object, Object> order = redis.opsForHash().entries(keys.order(saleId, skuId, orderId));
        if (order.isEmpty()) {
            throw new NotFoundException("Order not found: " + orderId);
        }
        return toOrderStatus(order);
    }

    private SaleSkuDetailsResponse skuDetails(String saleId, String skuId) {
        Map<Object, Object> meta = redis.opsForHash().entries(keys.skuMeta(saleId, skuId));
        if (meta.isEmpty()) {
            throw new IllegalStateException("Missing SKU metadata for sale: " + saleId + "/" + skuId);
        }
        Long remainingStock = redis.opsForList().size(keys.stock(saleId, skuId));
        return new SaleSkuDetailsResponse(
            required(meta, "skuId"),
            required(meta, "title"),
            parseLong(meta, "priceCents"),
            parseLong(meta, "originalPriceCents"),
            Instant.ofEpochMilli(parseLong(meta, "startsAtEpochMillis")),
            Instant.ofEpochMilli(parseLong(meta, "endsAtEpochMillis")),
            required(meta, "status"),
            remainingStock == null ? 0 : remainingStock,
            remainingStock == null || remainingStock <= 0 ? "Sold out" : "Limited"
        );
    }

    private PurchaseAttemptResponse duplicatePurchase(String saleId, String skuId, String existingOrderId) {
        Map<Object, Object> order = redis.opsForHash().entries(keys.order(saleId, skuId, existingOrderId));
        Instant expiresAt = order.isEmpty()
            ? null
            : Instant.ofEpochMilli(parseLong(order, "expiresAtEpochMillis"));
        return new PurchaseAttemptResponse(
            existingOrderId,
            "DUPLICATE",
            expiresAt,
            "User already has an active reservation for this sale."
        );
    }

    private OrderStatusResponse toOrderStatus(Map<Object, Object> order) {
        return new OrderStatusResponse(
            required(order, "orderId"),
            required(order, "saleId"),
            required(order, "skuId"),
            required(order, "userId"),
            required(order, "status"),
            instant(order, "createdAtEpochMillis"),
            instant(order, "updatedAtEpochMillis"),
            instant(order, "expiresAtEpochMillis"),
            optional(order, "paymentId")
        );
    }

    private Instant instant(Map<Object, Object> map, String field) {
        String value = optional(map, field);
        return value == null ? null : Instant.ofEpochMilli(Long.parseLong(value));
    }

    private long parseLong(Map<Object, Object> map, String field) {
        return Long.parseLong(required(map, field));
    }

    private String required(Map<Object, Object> map, String field) {
        String value = optional(map, field);
        if (value == null) {
            throw new IllegalStateException("Missing Redis hash field: " + field);
        }
        return value;
    }

    private String optional(Map<Object, Object> map, String field) {
        Object value = map.get(field);
        return value == null ? null : value.toString();
    }

    private String value(List<?> result, int index) {
        if (result == null || result.size() <= index) {
            throw new IllegalStateException("Redis script returned an empty or truncated result");
        }
        Object value = result.get(index);
        if (value instanceof byte[] bytes) {
            return new String(bytes, StandardCharsets.UTF_8);
        }
        return Objects.toString(value, null);
    }
}
