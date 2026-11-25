package com.mall.search.mq;

import com.mall.search.service.ProductIndexService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * <p>描述: 商品索引全量同步定时任务（低峰期执行，默认关闭） </p>
 * <p>版权: &copy;highxin</p>
 *
 * @author highxin
 * @version 1.0.0
 * @since 2026/11/19
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "mall.search.index.full-sync-enabled", havingValue = "true", matchIfMissing = false)
public class ProductIndexSyncTask {

    private final ProductIndexService productIndexService;

    /**
     * 每天凌晨 3 点全量重建商品索引
     */
    @Scheduled(cron = "0 0 3 * * ?")
    public void fullSync() {
        log.info("商品索引全量同步开始");
        try {
            productIndexService.syncProductIndex();
            log.info("商品索引全量同步完成");
        } catch (Exception e) {
            log.error("商品索引全量同步失败", e);
        }
    }
}