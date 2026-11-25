package com.mall.mallcoupon.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.mall.mallcoupon.entity.CouponReceiveRecord;
import com.mall.mallcoupon.mapper.CouponReceiveRecordMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class CouponSeckillCompensationService {

    private final CouponReceiveRecordMapper recordMapper;
    private final CouponSeckillStockService stockService;

    /**
     * 消费失败时：标记流水失败 + 退还 Redis 预扣。
     * REQUIRES_NEW 保证即使外层事务回滚，失败记录和 Redis 补偿也能提交。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void fail(String requestId, String reason) {
        CouponReceiveRecord record = recordMapper.selectOne(
                Wrappers.<CouponReceiveRecord>lambdaQuery()
                        .eq(CouponReceiveRecord::getRequestId, requestId)
        );
        if (record == null) {
            log.warn("补偿时流水不存在: {}", requestId);
            return;
        }
        if (Integer.valueOf(1).equals(record.getStatus())) {
            return; // 已成功，不能退款
        }
        if (Integer.valueOf(2).equals(record.getStatus())) {
            return; // 已失败，幂等
        }

        int updated = recordMapper.update(null,
                Wrappers.<CouponReceiveRecord>lambdaUpdate()
                        .eq(CouponReceiveRecord::getRequestId, requestId)
                        .eq(CouponReceiveRecord::getStatus, 0)
                        .set(CouponReceiveRecord::getStatus, 2)
                        .set(CouponReceiveRecord::getFailReason, reason)
        );
        if (updated == 0) {
            // 另一个消费者已经把流水改成成功：不能退款，否则会超卖
            log.warn("补偿时流水已被其他消费者处理，跳过退款: requestId={}", requestId);
            return;
        }
        stockService.refund(record.getTemplateId(), record.getUserId(), requestId);
        log.info("秒杀补偿完成: requestId={}, reason={}", requestId, reason);
    }
}