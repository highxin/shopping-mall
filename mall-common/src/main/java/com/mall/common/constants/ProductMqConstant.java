package com.mall.common.constants;

/**
 * <p>描述: 商品相关 MQ 常量 </p>
 * <p>版权: &copy;highxin</p>
 *
 * @author highxin
 * @version 1.0.0
 * @since 2026/11/19
 */
public class ProductMqConstant {

    /**
     * 商品索引同步主题
     */
    public static final String PRODUCT_INDEX_TOPIC = "product-index-topic";

    /**
     * 商品索引同步消费者组
     */
    public static final String PRODUCT_INDEX_CONSUMER_GROUP = "mall-search-product-index-consumer";
}