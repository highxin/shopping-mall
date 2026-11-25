package com.mall.mallcoupon.support;

public final class CouponRedisKeys {

    private CouponRedisKeys() {
    }

    /**
     * 秒杀库存。
     * 大括号是 Redis Cluster 的 hash tag，保证同一个模板的 key 落在同一个 slot，
     * 这样 Lua 脚本可以一次操作多个 key。
     */
    public static String seckillStock(Long templateId) {
        return "coupon:seckill:{" + templateId + "}:stock";
    }

    public static String seckillUsers(Long templateId) {
        return "coupon:seckill:{" + templateId + "}:users";
    }

    public static String seckillRequest(Long templateId, String requestId) {
        return "coupon:seckill:{" + templateId + "}:req:" + requestId;
    }

    public static String seckillResult(Long templateId, String requestId) {
        return "coupon:seckill:{" + templateId + "}:result:" + requestId;
    }

    public static String template(Long templateId) {
        return "coupon:template:" + templateId;
    }

    public static String expireJobLock() {
        return "coupon:job:expire:lock";
    }
}