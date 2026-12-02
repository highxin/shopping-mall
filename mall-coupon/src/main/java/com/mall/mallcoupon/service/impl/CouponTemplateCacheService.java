package com.mall.mallcoupon.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mall.mallcoupon.entity.CouponTemplate;
import com.mall.mallcoupon.enums.CouponTypeEnum;
import com.mall.mallcoupon.enums.TemplateStatusEnum;
import com.mall.mallcoupon.mapper.CouponTemplateMapper;
import com.mall.mallcoupon.support.CouponRedisKeys;
import com.mall.mallcoupon.vo.CouponTemplateVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;

@Slf4j
@Service
@RequiredArgsConstructor
public class CouponTemplateCacheService {

    private static final String NULL_VALUE = "__NULL__";

    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;
    private final CouponTemplateMapper templateMapper;

    public CouponTemplateVO get(Long templateId) {
        String key = CouponRedisKeys.template(templateId);
        String cached = stringRedisTemplate.opsForValue().get(key);

        if (cached != null) {
            if (NULL_VALUE.equals(cached)) {
                return null; // 缓存穿透保护
            }
            try {
                return objectMapper.readValue(cached, CouponTemplateVO.class);
            } catch (Exception e) {
                log.warn("模板缓存反序列化失败，删除缓存。templateId={}", templateId, e);
                stringRedisTemplate.delete(key);
            }
        }

        CouponTemplate template = templateMapper.selectById(templateId);
        if (template == null) {
            // 空值缓存 2 分钟，防止恶意 ID 打穿数据库
            stringRedisTemplate.opsForValue()
                    .set(key, NULL_VALUE, Duration.ofMinutes(2));
            return null;
        }

        CouponTemplateVO vo = toVO(template);
        try {
            stringRedisTemplate.opsForValue().set(
                    key,
                    objectMapper.writeValueAsString(vo),
                    randomTtl()
            );
        } catch (Exception e) {
            log.warn("模板缓存写入失败。templateId={}", templateId, e);
        }
        return vo;
    }

    public void evict(Long templateId) {
        stringRedisTemplate.delete(CouponRedisKeys.template(templateId));
    }

    /**
     * 30 分钟 + 0~5 分钟随机值，避免同一批模板同时过期造成缓存雪崩。
     */
    private Duration randomTtl() {
        return Duration.ofMinutes(30)
                .plusSeconds(ThreadLocalRandom.current().nextInt(300));
    }

    private CouponTemplateVO toVO(CouponTemplate template) {
        CouponTemplateVO vo = new CouponTemplateVO();
        BeanUtils.copyProperties(template, vo);
        CouponTypeEnum type = CouponTypeEnum.of(template.getType());
        vo.setTypeDesc(type == null ? "" : type.getDesc());
        vo.setStatusDesc(TemplateStatusEnum.PUBLISHED.getCode().equals(template.getStatus())
                ? "已发布"
                : TemplateStatusEnum.OFFLINE.getCode().equals(template.getStatus()) ? "已下架" : "草稿");
        return vo;
    }
}