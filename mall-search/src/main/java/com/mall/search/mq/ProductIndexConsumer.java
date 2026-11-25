package com.mall.search.mq;

import com.mall.common.constants.ProductMqConstant;
import com.mall.common.dto.ProductIndexMessage;
import com.mall.common.enums.ProductIndexAction;
import com.mall.search.service.ProductIndexService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.springframework.stereotype.Component;

/**
 * <p>描述: 商品索引增量同步消费者 </p>
 * <p>版权: &copy;highxin</p>
 *
 * @author highxin
 * @version 1.0.0
 * @since 2026/11/19
 */
@Slf4j
@Component
@RequiredArgsConstructor
@RocketMQMessageListener(
        topic = ProductMqConstant.PRODUCT_INDEX_TOPIC,
        consumerGroup = ProductMqConstant.PRODUCT_INDEX_CONSUMER_GROUP
)
public class ProductIndexConsumer implements RocketMQListener<ProductIndexMessage> {

    private final ProductIndexService productIndexService;

    @Override
    public void onMessage(ProductIndexMessage message) {
        try {
            if (ProductIndexAction.DELETE.equals(message.getAction())) {
                productIndexService.deleteProductIndex(message.getSpuId());
            } else {
                productIndexService.upsertProductIndex(message.getSpuId());
            }
        } catch (Exception e) {
            log.error("商品索引增量同步失败 spuId={}, action={}", message.getSpuId(), message.getAction(), e);
            // 抛出异常交给 RocketMQ 重试，避免丢消息
            throw new RuntimeException(e);
        }
    }
}