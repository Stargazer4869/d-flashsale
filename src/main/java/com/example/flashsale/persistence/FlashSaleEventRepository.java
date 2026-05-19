package com.example.flashsale.persistence;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class FlashSaleEventRepository {

    private final JdbcTemplate jdbc;

    public FlashSaleEventRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public boolean persistIfNew(RedisSaleEvent event) {
        if (!insertEvent(event)) {
            return false;
        }

        int updated = jdbc.update(
            """
            UPDATE flash_sale_order_projection
               SET status = ?,
                   payment_id = ?,
                   token_id = COALESCE(?, token_id),
                   updated_at_epoch_millis = ?,
                   expires_at_epoch_millis = COALESCE(?, expires_at_epoch_millis)
             WHERE sale_id = ?
               AND sku_id = ?
               AND order_id = ?
            """,
            projectionStatus(event),
            event.paymentId(),
            event.tokenId(),
            event.occurredAtEpochMillis(),
            event.expiresAtEpochMillis(),
            event.saleId(),
            event.skuId(),
            event.orderId()
        );

        if (updated == 0) {
            jdbc.update(
                """
                INSERT INTO flash_sale_order_projection (
                    sale_id, sku_id, order_id, user_id, token_id, status, payment_id,
                    created_at_epoch_millis, updated_at_epoch_millis, expires_at_epoch_millis
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                event.saleId(),
                event.skuId(),
                event.orderId(),
                event.userId(),
                event.tokenId(),
                projectionStatus(event),
                event.paymentId(),
                "RESERVED".equals(event.eventType()) ? event.occurredAtEpochMillis() : null,
                event.occurredAtEpochMillis(),
                event.expiresAtEpochMillis()
            );
        }
        return true;
    }

    public int persistedEventCount() {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM flash_sale_order_events", Integer.class);
        return count == null ? 0 : count;
    }

    private boolean insertEvent(RedisSaleEvent event) {
        try {
            jdbc.update(
                """
                INSERT INTO flash_sale_order_events (
                    sale_id, sku_id, event_id, event_type, order_id, user_id, token_id, payment_id,
                    occurred_at_epoch_millis, expires_at_epoch_millis
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                event.saleId(),
                event.skuId(),
                event.eventId(),
                event.eventType(),
                event.orderId(),
                event.userId(),
                event.tokenId(),
                event.paymentId(),
                event.occurredAtEpochMillis(),
                event.expiresAtEpochMillis()
            );
            return true;
        } catch (DuplicateKeyException ignored) {
            return false;
        }
    }

    private String projectionStatus(RedisSaleEvent event) {
        return switch (event.eventType()) {
            case "RESERVED" -> "RESERVED";
            case "PAID" -> "PAID";
            case "EXPIRED" -> "EXPIRED";
            default -> throw new IllegalArgumentException("Unsupported event type: " + event.eventType());
        };
    }
}
