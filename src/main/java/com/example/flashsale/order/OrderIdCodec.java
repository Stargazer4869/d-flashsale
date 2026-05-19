package com.example.flashsale.order;

import com.example.flashsale.redis.KeyEncoding;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class OrderIdCodec {

    public String newOrderId(String saleId, String skuId) {
        return KeyEncoding.encode(saleId) + "." + KeyEncoding.encode(skuId) + "." + UUID.randomUUID();
    }

    public String saleIdFromOrderId(String orderId) {
        return routeFromOrderId(orderId).saleId();
    }

    public String skuIdFromOrderId(String orderId) {
        return routeFromOrderId(orderId).skuId();
    }

    public OrderRoute routeFromOrderId(String orderId) {
        String[] parts = orderId.split("\\.", 3);
        if (parts.length != 3 || parts[0].isBlank() || parts[1].isBlank() || parts[2].isBlank()) {
            throw new IllegalArgumentException("Order id does not contain encoded sale and SKU ids");
        }
        return new OrderRoute(KeyEncoding.decode(parts[0]), KeyEncoding.decode(parts[1]));
    }
}
