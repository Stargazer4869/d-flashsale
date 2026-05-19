local status = redis.call('HGET', KEYS[1], 'status')
if not status then
    return {'ORDER_NOT_FOUND'}
end

local sale_id = ARGV[1]
local sku_id = ARGV[2]
local order_id = ARGV[3]
local now = tonumber(ARGV[4])
local payment_id = ARGV[5]

if status == 'PAID' then
    return {'ALREADY_PAID', order_id}
end

if status ~= 'RESERVED' then
    return {status, order_id}
end

local expires_at = tonumber(redis.call('HGET', KEYS[1], 'expiresAtEpochMillis') or '0')
if expires_at > 0 and now > expires_at then
    return {'EXPIRED', order_id, tostring(expires_at)}
end

local user_id = redis.call('HGET', KEYS[1], 'userId') or ''
local token_id = redis.call('HGET', KEYS[1], 'tokenId') or ''

redis.call('HSET', KEYS[1],
    'status', 'PAID',
    'paymentId', payment_id,
    'paidAtEpochMillis', tostring(now),
    'updatedAtEpochMillis', tostring(now)
)
redis.call('ZREM', KEYS[2], order_id)
redis.call('XADD', KEYS[3], '*',
    'type', 'PAID',
    'saleId', sale_id,
    'skuId', sku_id,
    'orderId', order_id,
    'userId', user_id,
    'tokenId', token_id,
    'paymentId', payment_id,
    'status', 'PAID',
    'occurredAtEpochMillis', tostring(now),
    'expiresAtEpochMillis', tostring(expires_at)
)

return {'PAID', order_id, payment_id}
