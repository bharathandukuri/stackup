local key = KEYS[1]
local limit = tonumber(ARGV[1])
local window_ms = tonumber(ARGV[2])
local request_id = ARGV[3]

local t = redis.call('TIME')
local now_ms = tonumber(t[1]) * 1000 + math.floor(tonumber(t[2]) / 1000)
local cutoff_ms = now_ms - window_ms

redis.call('ZREMRANGEBYSCORE', key, '-inf', cutoff_ms)
local count = redis.call('ZCARD', key)

if count < limit then
    local member = tostring(now_ms) .. ':' .. request_id
    redis.call('ZADD', key, now_ms, member)
    redis.call('PEXPIRE', key, window_ms)

    local remaining = limit - (count + 1)
    local oldest = redis.call('ZRANGE', key, 0, 0, 'WITHSCORES')
    local reset_sec = math.max(1, math.ceil(window_ms / 1000))
    if oldest and #oldest >= 2 then
        local oldest_ms = tonumber(oldest[2])
        local ttl_ms = math.max(1, (oldest_ms + window_ms) - now_ms)
        reset_sec = math.max(1, math.ceil(ttl_ms / 1000))
    end
    return {1, remaining, reset_sec, 0}
end

-- Blocked requests must not shorten or extend the active window TTL.
local oldest = redis.call('ZRANGE', key, 0, 0, 'WITHSCORES')
local retry_sec = math.max(1, math.ceil(window_ms / 1000))
if oldest and #oldest >= 2 then
    local oldest_ms = tonumber(oldest[2])
    local wait_ms = math.max(1, (oldest_ms + window_ms) - now_ms)
    retry_sec = math.max(1, math.ceil(wait_ms / 1000))
end

return {0, 0, retry_sec, retry_sec}
