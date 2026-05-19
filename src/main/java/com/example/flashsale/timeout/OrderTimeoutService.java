package com.example.flashsale.timeout;

import com.example.flashsale.redis.RedisKeyFactory;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

@Service
public class OrderTimeoutService {

    private final StringRedisTemplate redis;
    private final RedisKeyFactory keys;
    private final Clock clock;
    private final DefaultRedisScript<List> expireOrderScript;

    public OrderTimeoutService(
        StringRedisTemplate redis,
        RedisKeyFactory keys,
        Clock clock,
        DefaultRedisScript<List> expireOrderScript
    ) {
        this.redis = redis;
        this.keys = keys;
        this.clock = clock;
        this.expireOrderScript = expireOrderScript;
    }

    public int processAllDueOrders(int batchSize) {
        Set<String> saleIds = redis.opsForSet().members(keys.salesSet());
        if (saleIds == null || saleIds.isEmpty()) {
            return 0;
        }
        long nowMillis = Instant.now(clock).toEpochMilli();
        int expired = 0;
        for (String saleId : saleIds) {
            Set<String> skuIds = redis.opsForSet().members(keys.saleSkus(saleId));
            if (skuIds != null) {
                for (String skuId : skuIds) {
                    expired += processDueOrders(saleId, skuId, nowMillis, batchSize);
                }
            }
        }
        return expired;
    }

    public int processDueOrders(String saleId, String skuId, long nowMillis, int batchSize) {
        Set<String> orderIds = redis.opsForZSet()
            .rangeByScore(keys.timeouts(saleId, skuId), 0, nowMillis, 0, batchSize);
        if (orderIds == null || orderIds.isEmpty()) {
            return 0;
        }

        int expired = 0;
        for (String orderId : orderIds) {
            String orderKey = keys.order(saleId, skuId, orderId);
            Object userId = redis.opsForHash().get(orderKey, "userId");
            if (userId == null) {
                redis.opsForZSet().remove(keys.timeouts(saleId, skuId), orderId);
                continue;
            }

            List<?> result = redis.execute(
                expireOrderScript,
                List.of(
                    orderKey,
                    keys.stock(saleId, skuId),
                    keys.user(saleId, skuId, userId.toString()),
                    keys.timeouts(saleId, skuId),
                    keys.events(saleId, skuId)
                ),
                saleId,
                skuId,
                orderId,
                Long.toString(nowMillis)
            );
            if ("EXPIRED".equals(value(result, 0))) {
                expired++;
            }
        }
        return expired;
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
