local key = KEYS[1]
local capacity = tonumber(ARGV[1])
local refill_tokens = tonumber(ARGV[2])
local window_ms = tonumber(ARGV[3])

local t = redis.call('TIME')
local now_ms = tonumber(t[1]) * 1000 + math.floor(tonumber(t[2]) / 1000)

local state = redis.call('HMGET', key, 'tokens', 'last_refill_ms')
local tokens = tonumber(state[1])
local last_refill_ms = tonumber(state[2])

if tokens == nil or last_refill_ms == nil then
    tokens = capacity
    last_refill_ms = now_ms
else
    local elapsed_ms = math.max(0, now_ms - last_refill_ms)
    local added = elapsed_ms * refill_tokens / window_ms
    tokens = math.min(capacity, tokens + added)
    last_refill_ms = now_ms
end

local full_refill_ms = math.ceil(capacity * window_ms / refill_tokens)
local ttl_ms = math.max(2 * window_ms, full_refill_ms)

if tokens >= 1 then
    tokens = tokens - 1
    redis.call('HSET', key, 'tokens', string.format('%.10f', tokens), 'last_refill_ms', tostring(last_refill_ms))
    redis.call('PEXPIRE', key, ttl_ms)

    local remaining = math.floor(tokens)
    local missing_tokens = capacity - tokens
    local reset_sec = 0
    if missing_tokens > 0 then
        reset_sec = math.max(1, math.ceil((missing_tokens * window_ms) / (refill_tokens * 1000)))
    end
    return {1, remaining, reset_sec, 0}
end

redis.call('HSET', key, 'tokens', string.format('%.10f', tokens), 'last_refill_ms', tostring(last_refill_ms))
redis.call('PEXPIRE', key, ttl_ms)

local needed = 1 - tokens
local retry_sec = math.max(1, math.ceil((needed * window_ms) / (refill_tokens * 1000)))
local reset_sec = math.max(retry_sec, math.ceil(((capacity - tokens) * window_ms) / (refill_tokens * 1000)))
return {0, 0, reset_sec, retry_sec}
