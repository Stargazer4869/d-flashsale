# Redis-Only Hot-Path Flash Sale

This is a Spring Boot implementation of a flash sale service where Redis is the authoritative hot-path ledger during the sale window.

## Hot Path

- `GET /sales/{saleId}` reads sale campaign data and SKU details from Redis.
- `POST /sales/{saleId}/skus/{skuId}/purchase-attempts` reserves SKU stock through one Redis Lua script.
- `GET /orders/{orderId}` reads order status from Redis.
- `POST /payments/callback` marks payable reservations as paid through one Redis Lua script.
- A timeout worker returns unpaid reservations to Redis stock through one Redis Lua script.
- A persistence worker replays Redis Stream events into an idempotent JDBC projection outside the purchase path.

## Run Locally

Start Redis in Podman:

```bash
./scripts/start-dependencies.sh
```

Start the app:

```bash
mvn spring-boot:run
```

A demo sale is seeded as `demo-sale` with `sku-demo-001` and `sku-demo-001-accessory`.

```bash
curl http://localhost:8080/sales/demo-sale
```

Create a reservation:

```bash
curl -X POST http://localhost:8080/sales/demo-sale/skus/sku-demo-001/purchase-attempts \
  -H 'Content-Type: application/json' \
  -d '{"userId":"user-1","idempotencyKey":"try-1"}'
```

Pay the reservation:

```bash
curl -X POST http://localhost:8080/payments/callback \
  -H 'Content-Type: application/json' \
  -d '{"saleId":"demo-sale","orderId":"ORDER_ID_FROM_PURCHASE","paymentId":"pay-1"}'
```

## Redis Consistency Notes

All inventory-changing operations are Lua scripts. Hot-path SKU keys use a Redis Cluster hash tag, for example:

```text
flashsale:{sale:<encodedSaleId>:sku:<encodedSkuId>}:stock
flashsale:{sale:<encodedSaleId>:sku:<encodedSkuId>}:order:<orderId>
flashsale:{sale:<encodedSaleId>:sku:<encodedSkuId>}:timeouts
flashsale:{sale:<encodedSaleId>:sku:<encodedSkuId>}:events
```

The relational database is not read or written synchronously by purchase attempts, payment callbacks, order status reads, or timeout processing. It receives events asynchronously from the Redis Stream.

## Tests

Integration tests use a project-scoped Podman Redis container named `d-flashsale-redis` on `127.0.0.1:6380`, so they do not flush or reuse unrelated local Redis containers.

```bash
mvn test
```
