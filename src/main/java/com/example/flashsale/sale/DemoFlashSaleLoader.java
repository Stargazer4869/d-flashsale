package com.example.flashsale.sale;

import com.example.flashsale.config.FlashSaleProperties;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "flashsale.demo", name = "enabled", havingValue = "true", matchIfMissing = true)
public class DemoFlashSaleLoader implements ApplicationRunner {

    private final FlashSaleAdminService adminService;
    private final FlashSaleProperties properties;
    private final Clock clock;

    public DemoFlashSaleLoader(
        FlashSaleAdminService adminService,
        FlashSaleProperties properties,
        Clock clock
    ) {
        this.adminService = adminService;
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    public void run(ApplicationArguments args) {
        FlashSaleProperties.Demo demo = properties.getDemo();
        Instant now = Instant.now(clock);
        adminService.initializeSale(new SaleDefinition(
            demo.getSaleId(),
            now.minusSeconds(60),
            now.plusSeconds(3600),
            List.of(
                new SkuDefinition(
                    demo.getSkuId(),
                    demo.getTitle(),
                    demo.getPriceCents(),
                    demo.getOriginalPriceCents(),
                    demo.getStockQuantity()
                ),
                new SkuDefinition(
                    demo.getSkuId() + "-accessory",
                    demo.getTitle() + " Accessory",
                    Math.max(1, demo.getPriceCents() / 4),
                    Math.max(1, demo.getOriginalPriceCents() / 4),
                    Math.max(1, demo.getStockQuantity() / 2)
                )
            )
        ));
    }
}
