package com.mall.mallgateway.filter;

import lombok.RequiredArgsConstructor;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class SeckillRateLimitFilter implements GlobalFilter, Ordered {

    private final ReactiveStringRedisTemplate stringRedisTemplate;
    private final DefaultRedisScript<Long> rateLimitScript;

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String path = exchange.getRequest().getURI().getPath();
        if (!path.endsWith("/seckill")) {
            return chain.filter(exchange);
        }
        String userId = exchange.getRequest().getHeaders().getFirst("userId");
        if (userId == null) {
            return chain.filter(exchange); // 交给 AuthGlobalFilter 处理
        }
        String key = "rate:seckill:" + userId;
        List<String> scriptArgs = List.of(
                "5",
                "1",
                String.valueOf(System.currentTimeMillis()),
                UUID.randomUUID().toString()
        );
        return stringRedisTemplate.execute(
                        rateLimitScript,
                        List.of(key),
                        scriptArgs
                )
                .next()
                .defaultIfEmpty(1L)
                .flatMap(allowed -> {
                    if (Long.valueOf(0L).equals(allowed)) {
                        exchange.getResponse().setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
                        return exchange.getResponse().setComplete();
                    }
                    return chain.filter(exchange);
                });
    }

    @Override
    public int getOrder() {
        // AuthGlobalFilter 是 -100，限流在鉴权之后
        return -50;
    }
}