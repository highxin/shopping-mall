package com.mall.mallcoupon.mq;

import com.mall.common.constants.CouponMqConstant;
import com.mall.mallcoupon.exception.CouponException;
import com.mall.mallcoupon.dto.CouponSeckillMessage;
import com.mall.mallcoupon.service.impl.CouponSeckillCompensationService;
import com.mall.mallcoupon.service.impl.CouponSeckillTxService;
import com.mall.mallcoupon.support.CouponRedisKeys;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Slf4j
@Component
@RequiredArgsConstructor
@RocketMQMessageListener(
        topic = CouponMqConstant.COUPON_SECKILL_TOPIC,
        consumerGroup = CouponMqConstant.COUPON_SECKILL_CONSUMER_GROUP
)
public class CouponSeckillConsumer implements RocketMQListener<CouponSeckillMessage> {

    private final CouponSeckillTxService txService;
    private final CouponSeckillCompensationService compensationService;
    private final StringRedisTemplate stringRedisTemplate;

    @Override
    public void onMessage(CouponSeckillMessage message) {
        try {
            Long couponId = txService.createCoupon(message);
            if (couponId != null) {
                try {
                    stringRedisTemplate.opsForValue().set(
                            CouponRedisKeys.seckillResult(message.getTemplateId(), message.getRequestId()),
                            "1:" + message.getUserId() + ":" + couponId,
                            Duration.ofMinutes(10)
                    );
                } catch (Exception e) {
                    // 缓存写失败不影响“已落库”这个事实，查结果时回退查 DB 即可
                    log.warn("秒杀结果缓存写入失败: requestId={}", message.getRequestId(), e);
                }
            }
        } catch (DuplicateKeyException e) {
            // 唯一键冲突：该用户已经领过（例如普通领券和秒杀撞车）
            compensationService.fail(message.getRequestId(), "您已领取过该券");
        } catch (CouponException e) {
            // 业务失败：库存不足等，标记失败并退还 Redis
            compensationService.fail(message.getRequestId(), e.getMessage());
        } catch (Exception e) {
            // 未知异常：抛出去让 RocketMQ 重试，不要吞掉
            log.error("秒杀消费失败，等待重试: requestId={}", message.getRequestId(), e);
            throw e;
        }
    }
}