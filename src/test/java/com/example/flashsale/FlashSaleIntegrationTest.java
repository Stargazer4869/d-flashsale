package com.example.flashsale;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.flashsale.payment.PaymentCallbackRequest;
import com.example.flashsale.payment.PaymentCallbackResponse;
import com.example.flashsale.payment.PaymentService;
import com.example.flashsale.persistence.FlashSaleEventRepository;
import com.example.flashsale.persistence.RedisEventPersistenceService;
import com.example.flashsale.redis.RedisKeyFactory;
import com.example.flashsale.sale.FlashSaleAdminService;
import com.example.flashsale.sale.FlashSaleService;
import com.example.flashsale.sale.OrderStatusResponse;
import com.example.flashsale.sale.PurchaseAttemptRequest;
import com.example.flashsale.sale.PurchaseAttemptResponse;
import com.example.flashsale.sale.SaleDefinition;
import com.example.flashsale.sale.SkuDefinition;
import com.example.flashsale.timeout.OrderTimeoutService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(properties = {
    "flashsale.demo.enabled=false",
    "flashsale.workers.timeout.enabled=false",
    "flashsale.workers.persistence.enabled=false"
})
class FlashSaleIntegrationTest {

    @DynamicPropertySource
    static void redisProperties(DynamicPropertyRegistry registry) {
        PodmanRedisDependency.ensureStarted();
        registry.add("spring.data.redis.host", () -> PodmanRedisDependency.HOST);
        registry.add("spring.data.redis.port", () -> PodmanRedisDependency.PORT);
    }

    @Autowired
    private FlashSaleAdminService adminService;

    @Autowired
    private FlashSaleService flashSaleService;

    @Autowired
    private PaymentService paymentService;

    @Autowired
    private OrderTimeoutService timeoutService;

    @Autowired
    private RedisEventPersistenceService persistenceService;

    @Autowired
    private FlashSaleEventRepository eventRepository;

    @Autowired
    private StringRedisTemplate redis;

    @Autowired
    private RedisKeyFactory keys;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void cleanState() {
        redis.execute((RedisCallback<Void>) connection -> {
            connection.serverCommands().flushDb();
            return null;
        });
        jdbc.update("DELETE FROM flash_sale_order_projection");
        jdbc.update("DELETE FROM flash_sale_order_events");
    }

    @Test
    void concurrentPurchaseAttemptsNeverOversell() throws Exception {
        String saleId = seedSale(25);
        int attempts = 300;
        ExecutorService executor = Executors.newFixedThreadPool(32);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<PurchaseAttemptResponse>> futures = new ArrayList<>();

        for (int i = 0; i < attempts; i++) {
            int userNumber = i;
            futures.add(executor.submit(() -> {
                start.await();
                return flashSaleService.purchase(
                    saleId,
                    skuId(saleId),
                    new PurchaseAttemptRequest("user-" + userNumber, "attempt-" + userNumber)
                );
            }));
        }

        start.countDown();
        List<PurchaseAttemptResponse> responses = new ArrayList<>();
        for (Future<PurchaseAttemptResponse> future : futures) {
            responses.add(future.get());
        }
        executor.shutdownNow();

        long reserved = responses.stream()
            .filter(response -> "RESERVED".equals(response.status()))
            .count();

        assertThat(reserved).isEqualTo(25);
        assertThat(redis.opsForSet().size(keys.orders(saleId, skuId(saleId)))).isEqualTo(25);
        assertThat(redis.opsForList().size(keys.stock(saleId, skuId(saleId)))).isZero();
    }

    @Test
    void duplicateUserReceivesExistingReservationWithoutConsumingStock() {
        String saleId = seedSale(3);

        PurchaseAttemptResponse first = flashSaleService.purchase(
            saleId,
            skuId(saleId),
            new PurchaseAttemptRequest("same-user", "attempt-1")
        );
        PurchaseAttemptResponse second = flashSaleService.purchase(
            saleId,
            skuId(saleId),
            new PurchaseAttemptRequest("same-user", "attempt-2")
        );

        assertThat(first.status()).isEqualTo("RESERVED");
        assertThat(second.status()).isEqualTo("DUPLICATE");
        assertThat(second.orderId()).isEqualTo(first.orderId());
        assertThat(redis.opsForSet().size(keys.orders(saleId, skuId(saleId)))).isEqualTo(1);
        assertThat(redis.opsForList().size(keys.stock(saleId, skuId(saleId)))).isEqualTo(2);
    }

    @Test
    void paymentBeforeTimeoutMarksOrderPaidAndRemovesTimeout() {
        String saleId = seedSale(1);
        PurchaseAttemptResponse reservation = flashSaleService.purchase(
            saleId,
            skuId(saleId),
            new PurchaseAttemptRequest("buyer", "attempt-1")
        );

        PaymentCallbackResponse payment = paymentService.handleCallback(
            new PaymentCallbackRequest(saleId, reservation.orderId(), "payment-1")
        );

        OrderStatusResponse order = flashSaleService.getOrder(reservation.orderId());
        assertThat(payment.accepted()).isTrue();
        assertThat(order.status()).isEqualTo("PAID");
        assertThat(order.skuId()).isEqualTo(skuId(saleId));
        assertThat(redis.opsForZSet().score(keys.timeouts(saleId, skuId(saleId)), reservation.orderId())).isNull();
        assertThat(redis.opsForList().size(keys.stock(saleId, skuId(saleId)))).isZero();
    }

    @Test
    void timeoutReturnsReservedStockToPool() {
        String saleId = seedSale(1);
        PurchaseAttemptResponse reservation = flashSaleService.purchase(
            saleId,
            skuId(saleId),
            new PurchaseAttemptRequest("slow-buyer", "attempt-1")
        );

        int expired = timeoutService.processDueOrders(
            saleId,
            skuId(saleId),
            reservation.expiresAt().toEpochMilli() + 1,
            10
        );

        OrderStatusResponse order = flashSaleService.getOrder(reservation.orderId());
        assertThat(expired).isEqualTo(1);
        assertThat(order.status()).isEqualTo("EXPIRED");
        assertThat(redis.opsForList().size(keys.stock(saleId, skuId(saleId)))).isEqualTo(1);
    }

    @Test
    void paymentAfterTimeoutIsRejectedAndRequiresCompensation() {
        String saleId = seedSale(1);
        PurchaseAttemptResponse reservation = flashSaleService.purchase(
            saleId,
            skuId(saleId),
            new PurchaseAttemptRequest("late-buyer", "attempt-1")
        );
        timeoutService.processDueOrders(saleId, skuId(saleId), reservation.expiresAt().toEpochMilli() + 1, 10);

        PaymentCallbackResponse payment = paymentService.handleCallback(
            new PaymentCallbackRequest(saleId, reservation.orderId(), "payment-late"),
            reservation.expiresAt().plusMillis(2)
        );

        OrderStatusResponse order = flashSaleService.getOrder(reservation.orderId());
        assertThat(payment.accepted()).isFalse();
        assertThat(payment.refundRequired()).isTrue();
        assertThat(order.status()).isEqualTo("EXPIRED");
        assertThat(redis.opsForList().size(keys.stock(saleId, skuId(saleId)))).isEqualTo(1);
    }

    @Test
    void paymentAndTimeoutRaceLeavesExactlyOneFinalState() throws Exception {
        String saleId = seedSale(1);
        PurchaseAttemptResponse reservation = flashSaleService.purchase(
            saleId,
            skuId(saleId),
            new PurchaseAttemptRequest("racing-buyer", "attempt-1")
        );

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        Future<PaymentCallbackResponse> payment = executor.submit(() -> {
            start.await();
            return paymentService.handleCallback(
                new PaymentCallbackRequest(saleId, reservation.orderId(), "payment-race"),
                reservation.expiresAt().minusMillis(1)
            );
        });
        Future<Integer> expiration = executor.submit(() -> {
            start.await();
            return timeoutService.processDueOrders(saleId, skuId(saleId), reservation.expiresAt().toEpochMilli() + 1, 10);
        });

        start.countDown();
        payment.get();
        expiration.get();
        executor.shutdownNow();

        OrderStatusResponse order = flashSaleService.getOrder(reservation.orderId());
        Long stock = redis.opsForList().size(keys.stock(saleId, skuId(saleId)));
        assertThat(order.status()).isIn("PAID", "EXPIRED");
        if ("PAID".equals(order.status())) {
            assertThat(stock).isZero();
        } else {
            assertThat(stock).isEqualTo(1);
        }
    }

    @Test
    void redisStreamReplayIntoJdbcProjectionIsIdempotent() {
        String saleId = seedSale(1);
        PurchaseAttemptResponse reservation = flashSaleService.purchase(
            saleId,
            skuId(saleId),
            new PurchaseAttemptRequest("persisted-buyer", "attempt-1")
        );
        paymentService.handleCallback(new PaymentCallbackRequest(saleId, reservation.orderId(), "payment-1"));

        int firstPass = persistenceService.persistSaleEvents(saleId, 100);
        RedisEventPersistenceService replayingService =
            new RedisEventPersistenceService(redis, keys, eventRepository);
        int replayPass = replayingService.persistSaleEvents(saleId, 100);

        assertThat(firstPass).isEqualTo(2);
        assertThat(replayPass).isZero();
        assertThat(eventRepository.persistedEventCount()).isEqualTo(2);
        String status = jdbc.queryForObject(
            "SELECT status FROM flash_sale_order_projection WHERE sale_id = ? AND sku_id = ? AND order_id = ?",
            String.class,
            saleId,
            skuId(saleId),
            reservation.orderId()
        );
        assertThat(status).isEqualTo("PAID");
    }

    @Test
    void sameUserCanReserveDifferentSkusButNotTheSameSkuTwice() {
        String saleId = seedMultiSkuSale(2, 2);

        PurchaseAttemptResponse firstSku = flashSaleService.purchase(
            saleId,
            "sku-a-" + saleId,
            new PurchaseAttemptRequest("multi-user", "attempt-a")
        );
        PurchaseAttemptResponse duplicateFirstSku = flashSaleService.purchase(
            saleId,
            "sku-a-" + saleId,
            new PurchaseAttemptRequest("multi-user", "attempt-a-duplicate")
        );
        PurchaseAttemptResponse secondSku = flashSaleService.purchase(
            saleId,
            "sku-b-" + saleId,
            new PurchaseAttemptRequest("multi-user", "attempt-b")
        );

        assertThat(firstSku.status()).isEqualTo("RESERVED");
        assertThat(duplicateFirstSku.status()).isEqualTo("DUPLICATE");
        assertThat(duplicateFirstSku.orderId()).isEqualTo(firstSku.orderId());
        assertThat(secondSku.status()).isEqualTo("RESERVED");
        assertThat(secondSku.orderId()).isNotEqualTo(firstSku.orderId());
        assertThat(redis.opsForList().size(keys.stock(saleId, "sku-a-" + saleId))).isEqualTo(1);
        assertThat(redis.opsForList().size(keys.stock(saleId, "sku-b-" + saleId))).isEqualTo(1);
    }

    @Test
    void purchaseAttemptConsumesOnlyTheRequestedSkuStock() {
        String saleId = seedMultiSkuSale(1, 3);

        PurchaseAttemptResponse response = flashSaleService.purchase(
            saleId,
            "sku-a-" + saleId,
            new PurchaseAttemptRequest("sku-specific-user", "attempt-a")
        );

        assertThat(response.status()).isEqualTo("RESERVED");
        assertThat(redis.opsForList().size(keys.stock(saleId, "sku-a-" + saleId))).isZero();
        assertThat(redis.opsForList().size(keys.stock(saleId, "sku-b-" + saleId))).isEqualTo(3);
    }

    private String seedSale(int stockQuantity) {
        String saleId = "sale-" + UUID.randomUUID();
        Instant now = Instant.now();
        adminService.initializeSale(new SaleDefinition(
            saleId,
            now.minusSeconds(60),
            now.plusSeconds(3600),
            List.of(new SkuDefinition(
                skuId(saleId),
                "Flash Sale Test Item",
                1999,
                9999,
                stockQuantity
            ))
        ));
        return saleId;
    }

    private String seedMultiSkuSale(int skuAStock, int skuBStock) {
        String saleId = "sale-" + UUID.randomUUID();
        Instant now = Instant.now();
        adminService.initializeSale(new SaleDefinition(
            saleId,
            now.minusSeconds(60),
            now.plusSeconds(3600),
            List.of(
                new SkuDefinition("sku-a-" + saleId, "Flash Sale Test Item A", 1999, 9999, skuAStock),
                new SkuDefinition("sku-b-" + saleId, "Flash Sale Test Item B", 2999, 10999, skuBStock)
            )
        ));
        return saleId;
    }

    private String skuId(String saleId) {
        return "sku-" + saleId;
    }
}
