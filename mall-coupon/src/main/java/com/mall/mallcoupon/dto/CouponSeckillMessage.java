package com.mall.mallcoupon.dto;

import lombok.Data;

import java.io.Serializable;

@Data
public class CouponSeckillMessage implements Serializable {

    private String requestId;

    private Long templateId;

    private Long userId;

    /**
     * 领取时间（epoch millis）。
     * 不要直接在 MQ 消息里传 LocalDateTime：RocketMQ 的 Jackson 转换器不一定注册
     * JavaTimeModule，容易出现序列化/反序列化失败。消息体用 Long/String 最稳。
     */
    private Long receiveTimeMillis;
}