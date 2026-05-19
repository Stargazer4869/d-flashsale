package com.example.flashsale.payment;

import com.example.flashsale.api.BadRequestException;
import com.example.flashsale.api.NotFoundException;
import com.example.flashsale.order.OrderIdCodec;
import com.example.flashsale.order.OrderRoute;
import com.example.flashsale.redis.RedisKeyFactory;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

@Service
public class PaymentService {

    private final StringRedisTemplate redis;
    private final RedisKeyFactory keys;
    private final OrderIdCodec orderIdCodec;
    private final Clock clock;
    private final DefaultRedisScript<List> paymentCallbackScript;

    public PaymentService(
        StringRedisTemplate redis,
        RedisKeyFactory keys,
        OrderIdCodec orderIdCodec,
        Clock clock,
        DefaultRedisScript<List> paymentCallbackScript
    ) {
        this.redis = redis;
        this.keys = keys;
        this.orderIdCodec = orderIdCodec;
        this.clock = clock;
        this.paymentCallbackScript = paymentCallbackScript;
    }

    public PaymentCallbackResponse handleCallback(PaymentCallbackRequest request) {
        return handleCallback(request, Instant.now(clock));
    }

    public PaymentCallbackResponse handleCallback(PaymentCallbackRequest request, Instant now) {
        OrderRoute route = orderIdCodec.routeFromOrderId(request.orderId());
        if (!route.saleId().equals(request.saleId())) {
            throw new BadRequestException("Order id does not belong to sale: " + request.saleId());
        }

        List<?> result = redis.execute(
            paymentCallbackScript,
            List.of(
                keys.order(request.saleId(), route.skuId(), request.orderId()),
                keys.timeouts(request.saleId(), route.skuId()),
                keys.events(request.saleId(), route.skuId())
            ),
            request.saleId(),
            route.skuId(),
            request.orderId(),
            Long.toString(now.toEpochMilli()),
            request.paymentId()
        );

        String code = value(result, 0);
        return switch (code) {
            case "PAID" -> new PaymentCallbackResponse(
                request.orderId(),
                "PAID",
                true,
                false,
                "Payment accepted."
            );
            case "ALREADY_PAID" -> new PaymentCallbackResponse(
                request.orderId(),
                "PAID",
                true,
                false,
                "Payment callback was already applied."
            );
            case "EXPIRED" -> new PaymentCallbackResponse(
                request.orderId(),
                "EXPIRED",
                false,
                true,
                "Reservation expired before payment was accepted."
            );
            case "ORDER_NOT_FOUND" -> throw new NotFoundException("Order not found: " + request.orderId());
            default -> new PaymentCallbackResponse(
                request.orderId(),
                code,
                false,
                false,
                "Payment was not accepted because the order is not payable."
            );
        };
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
