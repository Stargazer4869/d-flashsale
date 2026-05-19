package com.example.flashsale.persistence;

import com.example.flashsale.redis.RedisKeyFactory;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.connection.stream.StreamOffset;
import org.springframework.data.redis.connection.stream.StreamReadOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

@Service
public class RedisEventPersistenceService {

    private final StringRedisTemplate redis;
    private final RedisKeyFactory keys;
    private final FlashSaleEventRepository repository;
    private final Map<String, String> offsets = new ConcurrentHashMap<>();

    public RedisEventPersistenceService(
        StringRedisTemplate redis,
        RedisKeyFactory keys,
        FlashSaleEventRepository repository
    ) {
        this.redis = redis;
        this.keys = keys;
        this.repository = repository;
    }

    public int persistAvailableEvents(int batchSize) {
        Set<String> saleIds = redis.opsForSet().members(keys.salesSet());
        if (saleIds == null || saleIds.isEmpty()) {
            return 0;
        }

        int persisted = 0;
        for (String saleId : saleIds) {
            persisted += persistSaleEvents(saleId, batchSize);
        }
        return persisted;
    }

    public int persistSaleEvents(String saleId, int batchSize) {
        Set<String> skuIds = redis.opsForSet().members(keys.saleSkus(saleId));
        if (skuIds == null || skuIds.isEmpty()) {
            return 0;
        }

        int persisted = 0;
        for (String skuId : skuIds) {
            persisted += persistSkuEvents(saleId, skuId, batchSize);
        }
        return persisted;
    }

    public int persistSkuEvents(String saleId, String skuId, int batchSize) {
        String eventKey = keys.events(saleId, skuId);
        String offsetKey = saleId + "/" + skuId;
        String lastOffset = offsets.getOrDefault(offsetKey, "0-0");
        List<MapRecord<String, Object, Object>> records = redis.opsForStream().read(
            StreamReadOptions.empty().count(batchSize),
            StreamOffset.create(eventKey, ReadOffset.from(lastOffset))
        );
        if (records == null || records.isEmpty()) {
            return 0;
        }

        int persisted = 0;
        for (MapRecord<String, Object, Object> record : records) {
            RedisSaleEvent event = RedisSaleEvent.from(record.getId().getValue(), record.getValue());
            if (repository.persistIfNew(event)) {
                persisted++;
            }
            offsets.put(offsetKey, record.getId().getValue());
        }
        return persisted;
    }
}
