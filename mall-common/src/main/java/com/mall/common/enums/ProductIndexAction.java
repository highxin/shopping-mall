package com.mall.common.enums;

import lombok.Getter;

/**
 * <p>描述: 商品索引同步操作类型 </p>
 * <p>版权: &copy;highxin</p>
 *
 * @author highxin
 * @version 1.0.0
 * @since 2026/11/19
 */
@Getter
public enum ProductIndexAction {

    /**
     * 新增或更新商品索引
     */
    UPSERT(1, "新增/更新"),

    /**
     * 删除商品索引
     */
    DELETE(2, "删除");

    private final Integer code;
    private final String desc;

    ProductIndexAction(Integer code, String desc) {
        this.code = code;
        this.desc = desc;
    }
}