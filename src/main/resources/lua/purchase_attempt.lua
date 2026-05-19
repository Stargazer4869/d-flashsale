local sale_status = redis.call('HGET', KEYS[1], 'status')
if not sale_status then
    return {'SKU_NOT_FOUND'}
end

if sale_status ~= 'ACTIVE' then
    return {'SALE_NOT_ACTIVE'}
end

local now = tonumber(ARGV[5])
local start_at = tonumber(redis.call('HGET', KEYS[1], 'startsAtEpochMillis') or '0')
local ends_at = tonumber(redis.call('HGET', KEYS[1], 'endsAtEpochMillis') or '0')

if now < start_at then
    return {'SALE_NOT_STARTED'}
end

if ends_at > 0 and now > ends_at then
    return {'SALE_ENDED'}
end

local existing_order_id = redis.call('GET', KEYS[3])
if existing_order_id then
    return {'DUPLICATE', existing_order_id}
end

local token_id = redis.call('LPOP', KEYS[2])
if not token_id then
    return {'SOLD_OUT'}
end

local sale_id = ARGV[1]
local sku_id = ARGV[2]
local user_id = ARGV[3]
local order_id = ARGV[4]
local reservation_ttl_millis = tonumber(ARGV[6])
local expires_at = now + reservation_ttl_millis

redis.call('HSET', KEYS[4],
    'saleId', sale_id,
    'skuId', sku_id,
    'userId', user_id,
    'orderId', order_id,
    'tokenId', token_id,
    'status', 'RESERVED',
    'createdAtEpochMillis', tostring(now),
    'updatedAtEpochMillis', tostring(now),
    'expiresAtEpochMillis', tostring(expires_at)
)
redis.call('SADD', KEYS[5], order_id)
redis.call('SET', KEYS[3], order_id)
redis.call('ZADD', KEYS[6], expires_at, order_id)
redis.call('XADD', KEYS[7], '*',
    'type', 'RESERVED',
    'saleId', sale_id,
    'skuId', sku_id,
    'orderId', order_id,
    'userId', user_id,
    'tokenId', token_id,
    'status', 'RESERVED',
    'occurredAtEpochMillis', tostring(now),
    'expiresAtEpochMillis', tostring(expires_at)
)

return {'RESERVED', order_id, token_id, tostring(expires_at)}
