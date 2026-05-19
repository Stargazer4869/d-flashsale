package com.example.flashsale;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.flashsale.payment.PaymentCallbackRequest;
import com.example.flashsale.payment.PaymentCallbackResponse;
import com.example.flashsale.sale.OrderStatusResponse;
import com.example.flashsale.sale.PurchaseAttemptRequest;
import com.example.flashsale.sale.PurchaseAttemptResponse;
import com.example.flashsale.sale.SaleDetailsResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
        "flashsale.demo.enabled=true",
        "flashsale.demo.sale-id=http-flow-sale",
        "flashsale.demo.sku-id=http-flow-sku",
        "flashsale.demo.title=HTTP Flow Flash Sale Item",
        "flashsale.demo.stock-quantity=2",
        "flashsale.workers.timeout.enabled=false",
        "flashsale.workers.persistence.enabled=false"
    }
)
class FlashSaleHttpFlowIntegrationTest {

    @DynamicPropertySource
    static void redisProperties(DynamicPropertyRegistry registry) {
        PodmanRedisDependency.ensureStarted();
        registry.add("spring.data.redis.host", () -> PodmanRedisDependency.HOST);
        registry.add("spring.data.redis.port", () -> PodmanRedisDependency.PORT);
    }

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate rest;

    @Test
    void demoSaleCanBeLoadedPurchasedAndPaid() {
        ResponseEntity<SaleDetailsResponse> saleResponse =
            rest.getForEntity(url("/sales/http-flow-sale"), SaleDetailsResponse.class);

        assertThat(saleResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(saleResponse.getBody()).isNotNull();
        assertThat(saleResponse.getBody().saleId()).isEqualTo("http-flow-sale");
        assertThat(saleResponse.getBody().status()).isEqualTo("ACTIVE");
        assertThat(saleResponse.getBody().skus()).hasSize(2);
        assertThat(saleResponse.getBody().skus())
            .anySatisfy(sku -> {
                assertThat(sku.skuId()).isEqualTo("http-flow-sku");
                assertThat(sku.remainingStock()).isEqualTo(2);
            });

        ResponseEntity<PurchaseAttemptResponse> purchaseResponse = rest.postForEntity(
            url("/sales/http-flow-sale/skus/http-flow-sku/purchase-attempts"),
            new PurchaseAttemptRequest("http-user-1", "attempt-1"),
            PurchaseAttemptResponse.class
        );

        assertThat(purchaseResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(purchaseResponse.getBody()).isNotNull();
        assertThat(purchaseResponse.getBody().status()).isEqualTo("RESERVED");
        assertThat(purchaseResponse.getBody().orderId()).isNotBlank();
        assertThat(purchaseResponse.getBody().expiresAt()).isNotNull();

        String orderId = purchaseResponse.getBody().orderId();
        ResponseEntity<OrderStatusResponse> reservedOrder =
            rest.getForEntity(url("/orders/" + orderId), OrderStatusResponse.class);

        assertThat(reservedOrder.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(reservedOrder.getBody()).isNotNull();
        assertThat(reservedOrder.getBody().status()).isEqualTo("RESERVED");
        assertThat(reservedOrder.getBody().skuId()).isEqualTo("http-flow-sku");

        ResponseEntity<PaymentCallbackResponse> paymentResponse = rest.postForEntity(
            url("/payments/callback"),
            new PaymentCallbackRequest("http-flow-sale", orderId, "payment-http-1"),
            PaymentCallbackResponse.class
        );

        assertThat(paymentResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(paymentResponse.getBody()).isNotNull();
        assertThat(paymentResponse.getBody().accepted()).isTrue();
        assertThat(paymentResponse.getBody().status()).isEqualTo("PAID");

        ResponseEntity<OrderStatusResponse> paidOrder =
            rest.getForEntity(url("/orders/" + orderId), OrderStatusResponse.class);

        assertThat(paidOrder.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(paidOrder.getBody()).isNotNull();
        assertThat(paidOrder.getBody().status()).isEqualTo("PAID");
        assertThat(paidOrder.getBody().skuId()).isEqualTo("http-flow-sku");
        assertThat(paidOrder.getBody().paymentId()).isEqualTo("payment-http-1");
    }

    private String url(String path) {
        return "http://localhost:" + port + path;
    }
}
