package com.example.flashsale.persistence;

import com.example.flashsale.config.FlashSaleProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "flashsale.workers.persistence", name = "enabled", havingValue = "true", matchIfMissing = true)
public class RedisEventPersistenceWorker {

    private final RedisEventPersistenceService persistenceService;
    private final FlashSaleProperties properties;

    public RedisEventPersistenceWorker(
        RedisEventPersistenceService persistenceService,
        FlashSaleProperties properties
    ) {
        this.persistenceService = persistenceService;
        this.properties = properties;
    }

    @Scheduled(fixedDelayString = "${flashsale.workers.persistence.fixed-delay-ms:1000}")
    public void persistEvents() {
        persistenceService.persistAvailableEvents(properties.getWorkers().getPersistence().getBatchSize());
    }
}
