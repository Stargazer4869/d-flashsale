package com.example.flashsale.timeout;

import com.example.flashsale.config.FlashSaleProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "flashsale.workers.timeout", name = "enabled", havingValue = "true", matchIfMissing = true)
public class OrderTimeoutWorker {

    private final OrderTimeoutService timeoutService;
    private final FlashSaleProperties properties;

    public OrderTimeoutWorker(OrderTimeoutService timeoutService, FlashSaleProperties properties) {
        this.timeoutService = timeoutService;
        this.properties = properties;
    }

    @Scheduled(fixedDelayString = "${flashsale.workers.timeout.fixed-delay-ms:500}")
    public void expireDueOrders() {
        timeoutService.processAllDueOrders(properties.getWorkers().getTimeout().getBatchSize());
    }
}
