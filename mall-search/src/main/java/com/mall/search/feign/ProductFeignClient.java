package com.mall.search.feign;

import com.mall.common.dto.PageResult;
import com.mall.common.dto.ProductIndexDTO;
import com.mall.common.result.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient("mall-product")
public interface ProductFeignClient {

    /**
     * 分页查询商品索引数据（全量同步）
     */
    @GetMapping("/product/spu/search")
    Result<PageResult<ProductIndexDTO>> listForSearch(
            @RequestParam("page") long page,
            @RequestParam("size") long size
    );

    /**
     * 查询单个商品的索引数据（增量同步）
     */
    @GetMapping("/product/spu/search/{id}")
    Result<ProductIndexDTO> getProductIndex(@PathVariable("id") Long id);
}