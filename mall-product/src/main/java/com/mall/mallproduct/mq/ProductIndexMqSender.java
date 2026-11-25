package com.mall.mallproduct.mq;

import com.mall.common.constants.ProductMqConstant;
import com.mall.common.dto.ProductIndexMessage;
import com.mall.common.enums.ProductIndexAction;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.springframework.stereotype.Component;

/**
 * <p>描述: 商品索引同步消息发送器 </p>
 * <p>版权: &copy;highxin</p>
 *
 * @author highxin
 * @version 1.0.0
 * @since 2026/11/19
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ProductIndexMqSender {

    private final RocketMQTemplate rocketMQTemplate;

    /**
     * 发送新增/更新索引消息（SPU 或 SKU 变更后调用）
     */
    public void sendIndexUpsert(Long spuId) {
        send(new ProductIndexMessage(spuId, ProductIndexAction.UPSERT));
    }

    /**
     * 发送删除索引消息（SPU 删除后调用）
     */
    public void sendIndexDelete(Long spuId) {
        send(new ProductIndexMessage(spuId, ProductIndexAction.DELETE));
    }

    private void send(ProductIndexMessage message) {
        try {
            rocketMQTemplate.syncSend(
                    ProductMqConstant.PRODUCT_INDEX_TOPIC,
                    message,
                    3000
            );
        } catch (Exception e) {
            // 索引同步失败不影响主流程，残留数据由全量同步兜底
            log.error("商品索引同步消息发送失败 spuId={}, action={}, error={}",
                    message.getSpuId(), message.getAction(), e.getMessage(), e);
        }
    }
}