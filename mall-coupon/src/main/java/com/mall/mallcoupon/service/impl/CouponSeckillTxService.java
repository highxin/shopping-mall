package com.mall.mallcoupon.service.impl;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.mall.mallcoupon.dto.CouponSeckillMessage;
import com.mall.mallcoupon.exception.CouponException;
import com.mall.mallcoupon.entity.Coupon;
import com.mall.mallcoupon.entity.CouponReceiveRecord;
import com.mall.mallcoupon.entity.CouponTemplate;
import com.mall.mallcoupon.enums.CouponErrorCode;
import com.mall.mallcoupon.enums.CouponStatusEnum;
import com.mall.mallcoupon.enums.IssueTypeEnum;
import com.mall.mallcoupon.enums.ValidTypeEnum;
import com.mall.mallcoupon.mapper.CouponMapper;
import com.mall.mallcoupon.mapper.CouponReceiveRecordMapper;
import com.mall.mallcoupon.mapper.CouponTemplateMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

@Slf4j
@Service
@RequiredArgsConstructor
public class CouponSeckillTxService {

    private final CouponTemplateMapper templateMapper;
    private final CouponMapper couponMapper;
    private final CouponReceiveRecordMapper recordMapper;

    /**
     * 消费者落库：扣 DB 库存 + 插券 + 更新流水，同一个本地事务。
     */
    @Transactional(rollbackFor = Exception.class)
    public Long createCoupon(CouponSeckillMessage message) {
        CouponReceiveRecord record = recordMapper.selectOne(
                Wrappers.<CouponReceiveRecord>lambdaQuery()
                        .eq(CouponReceiveRecord::getRequestId, message.getRequestId())
        );
        if (record == null) {
            // 流水还没提交（发送 MQ 比插流水快）属于“可重试”异常。
            // 这里故意不用 BusinessException：消费者把 BusinessException 当作
            // 永久失败去补偿，会把一条本可以成功的消息误判为失败。
            throw new IllegalStateException("领取流水不存在: " + message.getRequestId());
        }
        if (Integer.valueOf(1).equals(record.getStatus())) {
            return record.getCouponId();
        }
        if (Integer.valueOf(2).equals(record.getStatus())) {
            return null;
        }

        CouponTemplate template = templateMapper.selectById(message.getTemplateId());
        if (template == null) {
            throw new CouponException(CouponErrorCode.TEMPLATE_NOT_FOUND);
        }

        // 注意：这里不再校验领取时间窗，因为 Lua 入口已经校验过；
        // 消息排队可能跨越活动结束时间，不能因此让已抢到的用户失败。
        int rows = templateMapper.decreaseStockForSeckill(message.getTemplateId());
        if (rows == 0) {
            throw new CouponException(CouponErrorCode.SOLD_OUT);
        }

        LocalDateTime receiveTime = message.getReceiveTimeMillis() == null
                ? LocalDateTime.now()
                : LocalDateTime.ofInstant(
                        Instant.ofEpochMilli(message.getReceiveTimeMillis()),
                        ZoneId.systemDefault());

        if (ValidTypeEnum.FIXED.getCode().equals(template.getValidType())
                && template.getValidEndTime().isBefore(receiveTime)) {
            throw new CouponException(CouponErrorCode.COUPON_EXPIRED);
        }

        Coupon coupon = new Coupon();
        coupon.setTemplateId(template.getId());
        coupon.setUserId(message.getUserId());
        coupon.setCouponNo("C" + IdWorker.getIdStr());
        coupon.setStatus(CouponStatusEnum.UNUSED.getCode());
        coupon.setReceiveTime(receiveTime);
        coupon.setSource(IssueTypeEnum.SECKILL.getCode());
        coupon.setVersion(0);

        if (ValidTypeEnum.FIXED.getCode().equals(template.getValidType())) {
            coupon.setStartTime(template.getValidStartTime());
            coupon.setEndTime(template.getValidEndTime());
        } else {
            // 相对有效期从“抢到的那一刻”开始算，而不是从消费者落库的那一刻
            coupon.setStartTime(receiveTime);
            coupon.setEndTime(receiveTime.plusDays(template.getValidDays()));
        }
        couponMapper.insert(coupon);

        int updated = recordMapper.update(null,
                Wrappers.<CouponReceiveRecord>lambdaUpdate()
                        .eq(CouponReceiveRecord::getRequestId, message.getRequestId())
                        .eq(CouponReceiveRecord::getStatus, 0)
                        .set(CouponReceiveRecord::getStatus, 1)
                        .set(CouponReceiveRecord::getCouponId, coupon.getId())
        );
        if (updated == 0) {
            throw new CouponException("领取流水状态更新失败");
        }
        return coupon.getId();
    }
}