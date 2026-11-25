package com.mall.common.dto;

import com.mall.common.enums.ProductIndexAction;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * <p>描述: 商品索引增量同步消息 </p>
 * <p>版权: &copy;highxin</p>
 *
 * @author highxin
 * @version 1.0.0
 * @since 2026/11/19
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ProductIndexMessage {

    /**
     * SPU ID
     */
    private Long spuId;

    /**
     * 索引操作类型
     */
    private ProductIndexAction action;
}