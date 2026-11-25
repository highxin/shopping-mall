package com.mall.mallcoupon.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.mall.common.constants.CouponMqConstant;
import com.mall.mallcoupon.exception.CouponException;
import com.mall.mallcoupon.dto.CouponSeckillMessage;
import com.mall.mallcoupon.entity.CouponReceiveRecord;
import com.mall.mallcoupon.entity.CouponTemplate;
import com.mall.mallcoupon.enums.CouponErrorCode;
import com.mall.mallcoupon.enums.IssueTypeEnum;
import com.mall.mallcoupon.enums.TemplateStatusEnum;
import com.mall.mallcoupon.enums.ValidTypeEnum;
import com.mall.mallcoupon.mapper.CouponReceiveRecordMapper;
import com.mall.mallcoupon.mapper.CouponTemplateMapper;
import com.mall.mallcoupon.service.CouponSeckillService;
import com.mall.mallcoupon.support.CouponRedisKeys;
import com.mall.mallcoupon.vo.SeckillResultVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class CouponSeckillServiceImpl implements CouponSeckillService {

    private static final int SOLD_OUT = 1;
    private static final int REPEAT_USER = 2;
    private static final int REPEAT_REQUEST = 3;
    private static final int NOT_WARMED = -1;

    private final CouponTemplateMapper templateMapper;
    private final CouponReceiveRecordMapper recordMapper;
    private final CouponSeckillStockService stockService;
    private final StringRedisTemplate stringRedisTemplate;
    private final DefaultRedisScript<Long> seckillScript;
    private final RocketMQTemplate rocketMQTemplate;

    @Value("${mall.coupon.seckill.request-ttl-seconds:600}")
    private long requestTtlSeconds;

    @Override
    public SeckillResultVO seckill(Long templateId, Long userId, String requestId) {
        CouponTemplate template = templateMapper.selectById(templateId);
        validate(template);

        // 校验请求ID
        String finalRequestId = normalizeRequestId(requestId);
        LocalDateTime now = LocalDateTime.now();

        // 用户集合要覆盖整个活动期，不能只活 10 分钟，否则活动没结束用户就能“再抢一次”
        long userSetTtlSeconds = Math.max(
                60,
                Duration.between(now, template.getReceiveEndTime()).plusDays(1).toSeconds()
        );

        List<String> keys = List.of(
                CouponRedisKeys.seckillStock(templateId),
                CouponRedisKeys.seckillUsers(templateId),
                CouponRedisKeys.seckillRequest(templateId, finalRequestId)
        );

        // 执行秒杀脚本
        Long result = stringRedisTemplate.execute(
                seckillScript,
                keys,
                userId.toString(),
                finalRequestId,
                String.valueOf(userSetTtlSeconds),
                String.valueOf(requestTtlSeconds)
        );

        if (result == null) {
            throw new CouponException("秒杀脚本执行失败，请重试");
        }

        if (result == NOT_WARMED) {
            throw new CouponException(CouponErrorCode.SECKILL_NOT_STARTED);
        }
        if (result == SOLD_OUT) {
            throw new CouponException(CouponErrorCode.SECKILL_SOLD_OUT);
        }
        if (result == REPEAT_USER) {
            throw new CouponException(CouponErrorCode.SECKILL_REPEAT);
        }
        if (result == REPEAT_REQUEST) {
            // 同一请求重复提交：不重复扣库存。先看原请求是否已经有结果，
            // 有结果就直接返回，不能永远让前端轮询“排队中”。
            CouponReceiveRecord existing = recordMapper.selectOne(
                    new LambdaQueryWrapper<CouponReceiveRecord>()
                            .eq(CouponReceiveRecord::getRequestId, finalRequestId)
                            .eq(CouponReceiveRecord::getTemplateId, templateId)
                            .eq(CouponReceiveRecord::getUserId, userId)
            );
            if (existing != null) {
                if (Integer.valueOf(1).equals(existing.getStatus())) {
                    return SeckillResultVO.builder()
                            .requestId(finalRequestId)
                            .status(1)
                            .message("抢券成功")
                            .couponId(existing.getCouponId())
                            .build();
                }
                if (Integer.valueOf(2).equals(existing.getStatus())) {
                    throw new CouponException(existing.getFailReason() == null
                            ? "抢券失败，请重试" : existing.getFailReason());
                }
            }
            return SeckillResultVO.queueing(finalRequestId);
        }

        // Lua 已扣减成功，写领取流水；用唯一 request_id 做幂等
        CouponReceiveRecord record = new CouponReceiveRecord();
        record.setRequestId(finalRequestId);
        record.setTemplateId(templateId);
        record.setUserId(userId);
        record.setStatus(0);
        try {
            recordMapper.insert(record);
        } catch (DuplicateKeyException e) {
            // 同一请求重复提交：先看原请求的处理结果
            CouponReceiveRecord existing = recordMapper.selectOne(
                    new LambdaQueryWrapper<CouponReceiveRecord>()
                            .eq(CouponReceiveRecord::getRequestId, finalRequestId)
                            .eq(CouponReceiveRecord::getTemplateId, templateId)
                            .eq(CouponReceiveRecord::getUserId, userId)
            );
            if (existing != null) {
                // 同一 requestId 已经有一条流水，说明这次是“旧请求重放”：
                // Lua 因为 request key 过期又扣了一次，必须退还这次多余的预扣。
                stockService.refund(templateId, userId, finalRequestId);
                if (Integer.valueOf(1).equals(existing.getStatus())) {
                    return SeckillResultVO.builder()
                            .requestId(finalRequestId)
                            .status(1)
                            .message("抢券成功")
                            .couponId(existing.getCouponId())
                            .build();
                }
                if (Integer.valueOf(2).equals(existing.getStatus())) {
                    throw new CouponException(existing.getFailReason() == null
                            ? "抢券失败，请重试" : existing.getFailReason());
                }
                return SeckillResultVO.queueing(finalRequestId);
            }
            // requestId 被其他用户/模板占用：这次 Lua 已经扣了库存，必须退还
            stockService.refund(templateId, userId, finalRequestId);
            throw new CouponException("请求号冲突，请重新发起");
        } catch (Exception e) {
            // 流水写不进去（数据库抖动/宕机）：Redis 已经扣了，必须退还，
            // 否则用户既拿不到券，库存还少了一张。
            log.error("写领取流水失败，回滚 Redis。templateId={}, userId={}, requestId={}",
                    templateId, userId, finalRequestId, e);
            stockService.refund(templateId, userId, finalRequestId);
            throw new CouponException("系统繁忙，请重试");
        }

        CouponSeckillMessage message = new CouponSeckillMessage();
        message.setRequestId(finalRequestId);
        message.setTemplateId(templateId);
        message.setUserId(userId);
        message.setReceiveTimeMillis(System.currentTimeMillis());

        try {
            rocketMQTemplate.syncSend(
                    CouponMqConstant.COUPON_SECKILL_TOPIC,
                    message,
                    3000
            );
        } catch (Exception e) {
            log.error("秒杀消息发送失败，回滚 Redis。templateId={}, userId={}, requestId={}",
                    templateId, userId, finalRequestId, e);
            try {
                // 先 CAS 标记失败：如果消费者其实已经成功，update 会是 0，不能退库存
                int updated = markRecordFailed(finalRequestId, "系统繁忙，请重试");
                if (updated > 0) {
                    stockService.refund(templateId, userId, finalRequestId);
                } else {
                    log.warn("消息发送失败但流水已被消费成功，跳过库存回滚: requestId={}",
                            finalRequestId);
                }
            } catch (Exception markException) {
                // 标记失败也失败了（数据库不可用）：先退 Redis，交给对账兜底
                log.error("标记失败流水异常，先回滚 Redis: requestId={}", finalRequestId, markException);
                stockService.refund(templateId, userId, finalRequestId);
            }
            throw new CouponException("抢券失败，请稍后重试");
        }

        return SeckillResultVO.queueing(finalRequestId);
    }

    @Override
    public SeckillResultVO result(Long templateId, String requestId, Long userId) {
        // 先看结果缓存（成功结果才写缓存），但必须校验 userId，防止越权查询
        String cached = stringRedisTemplate.opsForValue().get(
                CouponRedisKeys.seckillResult(templateId, requestId));
        if (cached != null) {
            String[] parts = cached.split(":", 3);
            if (parts.length == 3 && parts[1].equals(userId.toString()) && "1".equals(parts[0])) {
                return SeckillResultVO.builder()
                        .requestId(requestId)
                        .status(1)
                        .message("抢券成功")
                        .couponId(Long.valueOf(parts[2]))
                        .build();
            }
        }

        CouponReceiveRecord record = recordMapper.selectOne(
                new LambdaQueryWrapper<CouponReceiveRecord>()
                        .eq(CouponReceiveRecord::getRequestId, requestId)
                        .eq(CouponReceiveRecord::getTemplateId, templateId)
                        .eq(CouponReceiveRecord::getUserId, userId)
        );
        if (record == null) {
            throw new CouponException(CouponErrorCode.COUPON_NOT_FOUND);
        }
        return switch (record.getStatus()) {
            case 0 -> SeckillResultVO.queueing(requestId);
            case 1 -> SeckillResultVO.builder()
                    .requestId(requestId)
                    .status(1)
                    .message("抢券成功")
                    .couponId(record.getCouponId())
                    .build();
            default -> SeckillResultVO.builder()
                    .requestId(requestId)
                    .status(2)
                    .message(record.getFailReason() == null ? "抢券失败" : record.getFailReason())
                    .build();
        };
    }

    private void validate(CouponTemplate template) {
        if (template == null || !IssueTypeEnum.SECKILL.getCode().equals(template.getIssueType())) {
            throw new CouponException(CouponErrorCode.TEMPLATE_NOT_FOUND);
        }
        if (!TemplateStatusEnum.PUBLISHED.getCode().equals(template.getStatus())) {
            throw new CouponException(CouponErrorCode.TEMPLATE_NOT_PUBLISHED);
        }
        LocalDateTime now = LocalDateTime.now();
        if (now.isBefore(template.getReceiveStartTime())) {
            throw new CouponException(CouponErrorCode.SECKILL_NOT_STARTED);
        }
        if (now.isAfter(template.getReceiveEndTime())) {
            throw new CouponException(CouponErrorCode.SECKILL_ENDED);
        }
        if (ValidTypeEnum.FIXED.getCode().equals(template.getValidType())
                && template.getValidEndTime().isBefore(now)) {
            throw new CouponException(CouponErrorCode.COUPON_EXPIRED);
        }
        if (!stockService.isWarm(template.getId())) {
            throw new CouponException(CouponErrorCode.SECKILL_NOT_STARTED);
        }
    }

    private String normalizeRequestId(String requestId) {
        if (requestId == null || requestId.isBlank()) {
            return UUID.randomUUID().toString().replace("-", "");
        }
        // 只允许字母、数字、下划线、短横线：避免冒号破坏 Redis key/结果缓存的格式
        if (!requestId.matches("[A-Za-z0-9_-]{1,64}")) {
            throw new CouponException("requestId格式不合法");
        }
        return requestId;
    }

    private int markRecordFailed(String requestId, String reason) {
        return recordMapper.update(null,
                new LambdaUpdateWrapper<CouponReceiveRecord>()
                        .eq(CouponReceiveRecord::getRequestId, requestId)
                        .eq(CouponReceiveRecord::getStatus, 0)
                        .set(CouponReceiveRecord::getStatus, 2)
                        .set(CouponReceiveRecord::getFailReason, reason)
        );
    }
}