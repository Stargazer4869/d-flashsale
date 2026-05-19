local status = redis.call('HGET', KEYS[1], 'status')
if not status then
    redis.call('ZREM', KEYS[4], ARGV[3])
    return {'ORDER_NOT_FOUND'}
end

local sale_id = ARGV[1]
local sku_id = ARGV[2]
local order_id = ARGV[3]
local now = tonumber(ARGV[4])

if status ~= 'RESERVED' then
    redis.call('ZREM', KEYS[4], order_id)
    return {status, order_id}
end

local expires_at = tonumber(redis.call('HGET', KEYS[1], 'expiresAtEpochMillis') or '0')
if expires_at > now then
    return {'NOT_DUE', order_id, tostring(expires_at)}
end

local user_id = redis.call('HGET', KEYS[1], 'userId') or ''
local token_id = redis.call('HGET', KEYS[1], 'tokenId')
if not token_id then
    return {'TOKEN_NOT_FOUND', order_id}
end

redis.call('HSET', KEYS[1],
    'status', 'EXPIRED',
    'expiredAtEpochMillis', tostring(now),
    'updatedAtEpochMillis', tostring(now)
)
redis.call('RPUSH', KEYS[2], token_id)
redis.call('DEL', KEYS[3])
redis.call('ZREM', KEYS[4], order_id)
redis.call('XADD', KEYS[5], '*',
    'type', 'EXPIRED',
    'saleId', sale_id,
    'skuId', sku_id,
    'orderId', order_id,
    'userId', user_id,
    'tokenId', token_id,
    'status', 'EXPIRED',
    'occurredAtEpochMillis', tostring(now),
    'expiresAtEpochMillis', tostring(expires_at)
)

return {'EXPIRED', order_id, token_id}
