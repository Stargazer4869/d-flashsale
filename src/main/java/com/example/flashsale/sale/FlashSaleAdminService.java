package com.example.flashsale.sale;

import com.example.flashsale.redis.RedisKeyFactory;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.Assert;

@Service
public class FlashSaleAdminService {

    private static final int TOKEN_WRITE_CHUNK_SIZE = 1000;

    private final StringRedisTemplate redis;
    private final RedisKeyFactory keys;

    public FlashSaleAdminService(StringRedisTemplate redis, RedisKeyFactory keys) {
        this.redis = redis;
        this.keys = keys;
    }

    public void initializeSale(SaleDefinition sale) {
        validateSale(sale);
        deleteExistingSaleState(sale.saleId());

        Map<String, String> saleMeta = new HashMap<>();
        saleMeta.put("saleId", sale.saleId());
        saleMeta.put("startsAtEpochMillis", Long.toString(sale.startsAt().toEpochMilli()));
        saleMeta.put("endsAtEpochMillis", Long.toString(sale.endsAt().toEpochMilli()));
        saleMeta.put("status", "ACTIVE");
        saleMeta.put("skuCount", Integer.toString(sale.skus().size()));

        redis.opsForHash().putAll(keys.saleMeta(sale.saleId()), saleMeta);
        for (SkuDefinition sku : sale.skus()) {
            redis.opsForSet().add(keys.saleSkus(sale.saleId()), sku.skuId());
            redis.opsForHash().putAll(keys.skuMeta(sale.saleId(), sku.skuId()), skuMeta(sale, sku));
            writeStockTokens(sale.saleId(), sku.skuId(), sku.stockQuantity());
        }
        redis.opsForSet().add(keys.salesSet(), sale.saleId());
    }

    private void deleteExistingSaleState(String saleId) {
        Set<String> skuIds = redis.opsForSet().members(keys.saleSkus(saleId));
        if (skuIds != null) {
            skuIds.forEach(skuId -> deleteExistingSkuState(saleId, skuId));
        }
        redis.delete(List.of(
            keys.saleMeta(saleId),
            keys.saleSkus(saleId)
        ));
    }

    private void deleteExistingSkuState(String saleId, String skuId) {
        Set<String> orderIds = redis.opsForSet().members(keys.orders(saleId, skuId));
        if (orderIds != null) {
            for (String orderId : orderIds) {
                String orderKey = keys.order(saleId, skuId, orderId);
                Object userId = redis.opsForHash().get(orderKey, "userId");
                redis.delete(orderKey);
                if (userId != null) {
                    redis.delete(keys.user(saleId, skuId, userId.toString()));
                }
            }
        }
        redis.delete(List.of(
            keys.skuMeta(saleId, skuId),
            keys.stock(saleId, skuId),
            keys.orders(saleId, skuId),
            keys.timeouts(saleId, skuId),
            keys.events(saleId, skuId)
        ));
    }

    private Map<String, String> skuMeta(SaleDefinition sale, SkuDefinition sku) {
        Map<String, String> meta = new HashMap<>();
        meta.put("saleId", sale.saleId());
        meta.put("skuId", sku.skuId());
        meta.put("title", sku.title());
        meta.put("priceCents", Long.toString(sku.priceCents()));
        meta.put("originalPriceCents", Long.toString(sku.originalPriceCents()));
        meta.put("startsAtEpochMillis", Long.toString(sale.startsAt().toEpochMilli()));
        meta.put("endsAtEpochMillis", Long.toString(sale.endsAt().toEpochMilli()));
        meta.put("status", "ACTIVE");
        meta.put("stockQuantity", Integer.toString(sku.stockQuantity()));
        return meta;
    }

    private void writeStockTokens(String saleId, String skuId, int stockQuantity) {
        List<String> chunk = new ArrayList<>(TOKEN_WRITE_CHUNK_SIZE);
        for (int i = 1; i <= stockQuantity; i++) {
            chunk.add("token-" + saleId + "-" + skuId + "-" + i);
            if (chunk.size() == TOKEN_WRITE_CHUNK_SIZE) {
                redis.opsForList().rightPushAll(keys.stock(saleId, skuId), chunk);
                chunk.clear();
            }
        }
        if (!chunk.isEmpty()) {
            redis.opsForList().rightPushAll(keys.stock(saleId, skuId), chunk);
        }
    }

    private void validateSale(SaleDefinition sale) {
        Assert.hasText(sale.saleId(), "saleId is required");
        Assert.isTrue(sale.endsAt().isAfter(sale.startsAt()), "endsAt must be after startsAt");
        Assert.notEmpty(sale.skus(), "sale must contain at least one SKU");
        Set<String> seenSkuIds = new HashSet<>();
        for (SkuDefinition sku : sale.skus()) {
            Assert.hasText(sku.skuId(), "skuId is required");
            Assert.isTrue(seenSkuIds.add(sku.skuId()), "skuId must be unique within a sale");
            Assert.hasText(sku.title(), "title is required");
            Assert.isTrue(sku.stockQuantity() >= 0, "stockQuantity must be non-negative");
            Assert.isTrue(sku.priceCents() >= 0, "priceCents must be non-negative");
            Assert.isTrue(sku.originalPriceCents() >= sku.priceCents(), "originalPriceCents must be >= priceCents");
        }
    }
}
