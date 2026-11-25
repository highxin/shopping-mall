-- KEYS[1] = 限流 key
-- ARGV[1] = 窗口内最大请求数
-- ARGV[2] = 窗口秒数
-- ARGV[3] = 当前毫秒时间戳
-- ARGV[4] = 本次请求唯一标识
local now = tonumber(ARGV[3])
local windowStart = now - tonumber(ARGV[2]) * 1000
redis.call('ZREMRANGEBYSCORE', KEYS[1], 0, windowStart)
local count = redis.call('ZCARD', KEYS[1])
if count >= tonumber(ARGV[1]) then
    return 0
end
redis.call('ZADD', KEYS[1], now, ARGV[4])
redis.call('PEXPIRE', KEYS[1], tonumber(ARGV[2]) * 1000)
return 1