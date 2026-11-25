-- 秒杀原子脚本
-- KEYS[1] = 库存 key
-- KEYS[2] = 用户集合 key
-- KEYS[3] = 请求幂等 key
-- ARGV[1] = userId
-- ARGV[2] = requestId
-- ARGV[3] = 用户集合 TTL 秒（活动结束 + 1 天，不能太短）
-- ARGV[4] = 请求幂等 key TTL 秒（例如 600 秒）
--
-- 返回：
--   0  抢购成功
--   1  库存不足
--   2  该用户已抢过
--   3  该请求已处理过
--  -1  库存未初始化

if redis.call('EXISTS', KEYS[3]) == 1 then
    return 3
end

local stock = redis.call('GET', KEYS[1])
if not stock then
    return -1
end

if tonumber(stock) <= 0 then
    return 1
end

if redis.call('SISMEMBER', KEYS[2], ARGV[1]) == 1 then
    return 2
end

redis.call('SADD', KEYS[2], ARGV[1])
redis.call('EXPIRE', KEYS[2], ARGV[3])
redis.call('DECR', KEYS[1])
redis.call('SET', KEYS[3], '1', 'EX', ARGV[4])

return 0