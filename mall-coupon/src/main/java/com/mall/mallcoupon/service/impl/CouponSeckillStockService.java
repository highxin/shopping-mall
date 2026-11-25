package com.mall.mallcoupon.service.impl;

import com.mall.mallcoupon.entity.CouponTemplate;
import com.mall.mallcoupon.enums.IssueTypeEnum;
import com.mall.mallcoupon.support.CouponRedisKeys;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;

@Slf4j
@Service
@RequiredArgsConstructor
public class CouponSeckillStockService {

    private final StringRedisTemplate stringRedisTemplate;

    /**
     * 发布秒杀券时调用。用 setIfAbsent，绝不覆盖正在进行的活动库存。
     */
    public void warmUp(CouponTemplate template) {
        if (!IssueTypeEnum.SECKILL.getCode().equals(template.getIssueType())) {
            return;
        }
        String key = CouponRedisKeys.seckillStock(template.getId());
        Duration ttl = ttl(template);

        Boolean success = stringRedisTemplate.opsForValue()
                .setIfAbsent(key, String.valueOf(template.getRemainingStock()), ttl);
        if (Boolean.FALSE.equals(success)) {
            String current = stringRedisTemplate.opsForValue().get(key);
            log.warn("秒杀库存已存在，跳过预热。templateId={}, redisStock={}, dbStock={}",
                    template.getId(), current, template.getRemainingStock());
        } else {
            log.info("秒杀库存预热成功。templateId={}, stock={}, ttl={}",
                    template.getId(), template.getRemainingStock(), ttl);
        }
    }

    public boolean isWarm(Long templateId) {
        return Boolean.TRUE.equals(stringRedisTemplate.hasKey(
                CouponRedisKeys.seckillStock(templateId)));
    }

    /**
     * MQ 发送失败/消费失败时，把 Redis 的预扣还回去。
     * 注意：调用方必须先确认 request 还没成功，避免重复退款。
     */
    public void refund(Long templateId, Long userId, String requestId) {
        // 库存 key 已过期时不要再 INCR，否则会凭空创建一个“1”，污染对账
        String stockKey = CouponRedisKeys.seckillStock(templateId);
        if (Boolean.TRUE.equals(stringRedisTemplate.hasKey(stockKey))) {
            stringRedisTemplate.opsForValue().increment(stockKey);
        }
        stringRedisTemplate.opsForSet()
                .remove(CouponRedisKeys.seckillUsers(templateId), userId.toString());
        stringRedisTemplate.delete(CouponRedisKeys.seckillRequest(templateId, requestId));
    }

    private Duration ttl(CouponTemplate template) {
        Duration duration = Duration.between(LocalDateTime.now(), template.getReceiveEndTime())
                .plusDays(1);
        return duration.isNegative() ? Duration.ofHours(1) : duration;
    }
}