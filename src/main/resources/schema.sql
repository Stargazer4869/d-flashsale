CREATE TABLE IF NOT EXISTS flash_sale_order_events (
    sale_id VARCHAR(128) NOT NULL,
    sku_id VARCHAR(128) NOT NULL,
    event_id VARCHAR(128) NOT NULL,
    event_type VARCHAR(32) NOT NULL,
    order_id VARCHAR(256) NOT NULL,
    user_id VARCHAR(256) NOT NULL,
    token_id VARCHAR(256),
    payment_id VARCHAR(256),
    occurred_at_epoch_millis BIGINT NOT NULL,
    expires_at_epoch_millis BIGINT,
    PRIMARY KEY (sale_id, sku_id, event_id)
);

CREATE TABLE IF NOT EXISTS flash_sale_order_projection (
    sale_id VARCHAR(128) NOT NULL,
    sku_id VARCHAR(128) NOT NULL,
    order_id VARCHAR(256) NOT NULL,
    user_id VARCHAR(256) NOT NULL,
    token_id VARCHAR(256),
    status VARCHAR(32) NOT NULL,
    payment_id VARCHAR(256),
    created_at_epoch_millis BIGINT,
    updated_at_epoch_millis BIGINT NOT NULL,
    expires_at_epoch_millis BIGINT,
    PRIMARY KEY (sale_id, sku_id, order_id)
);
