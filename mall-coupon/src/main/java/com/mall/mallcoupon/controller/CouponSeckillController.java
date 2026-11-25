package com.mall.mallcoupon.controller;

import com.mall.common.result.Result;
import com.mall.mallcoupon.service.CouponSeckillService;
import com.mall.mallcoupon.vo.SeckillResultVO;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/coupon")
@RequiredArgsConstructor
public class CouponSeckillController {

    private final CouponSeckillService seckillService;

    @PostMapping("/{templateId}/seckill")
    public Result<SeckillResultVO> seckill(
            @PathVariable Long templateId,
            @RequestHeader Long userId,
            @RequestHeader(value = "X-Request-Id", required = false) String requestId) {
        return Result.success(seckillService.seckill(templateId, userId, requestId));
    }

    @GetMapping("/seckill/result")
    public Result<SeckillResultVO> result(
            @RequestParam Long templateId,
            @RequestParam String requestId,
            @RequestHeader Long userId) {
        return Result.success(seckillService.result(templateId, requestId, userId));
    }
}