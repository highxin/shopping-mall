package com.mall.mallcoupon.listener;

import com.mall.mallcoupon.event.CouponTemplateUpdatedEvent;
import com.mall.mallcoupon.service.impl.CouponTemplateCacheService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@RequiredArgsConstructor
public class CouponTemplateCacheListener {

    private final CouponTemplateCacheService cacheService;

    /**
     * 事务提交后再删缓存：
     * - 如果事务回滚，缓存不会被误删；
     * - 如果在事务提交前删，其他线程可能把旧值又写回来。
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onUpdated(CouponTemplateUpdatedEvent event) {
        cacheService.evict(event.templateId());
    }
}