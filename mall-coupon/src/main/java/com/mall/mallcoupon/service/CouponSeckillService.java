package com.mall.mallcoupon.service;

import com.mall.mallcoupon.vo.SeckillResultVO;

public interface CouponSeckillService {

    SeckillResultVO seckill(Long templateId, Long userId, String requestId);

    SeckillResultVO result(Long templateId, String requestId, Long userId);
}