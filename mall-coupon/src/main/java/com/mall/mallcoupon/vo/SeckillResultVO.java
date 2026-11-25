package com.mall.mallcoupon.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SeckillResultVO {

    private String requestId;

    /** 0排队中 1成功 2失败 */
    private Integer status;

    private String message;

    private Long couponId;

    public static SeckillResultVO queueing(String requestId) {
        return SeckillResultVO.builder()
                .requestId(requestId)
                .status(0)
                .message("排队中，请稍后查询")
                .build();
    }
}