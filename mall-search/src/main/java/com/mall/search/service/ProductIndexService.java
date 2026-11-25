package com.mall.search.service;

import cn.hutool.core.bean.BeanUtil;
import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.ElasticsearchException;
import co.elastic.clients.elasticsearch.core.BulkRequest;
import co.elastic.clients.elasticsearch.core.BulkResponse;
import co.elastic.clients.elasticsearch.core.bulk.BulkOperation;
import com.mall.common.dto.PageResult;
import com.mall.common.dto.ProductIndexDTO;
import com.mall.common.result.Result;
import com.mall.search.document.ProductDocument;
import com.mall.search.feign.ProductFeignClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.List;

/**
 * <p>描述: </p>
 * <p>版权: &copy;highxin</p>
 * 商品索引服务
 * @author highxin
 * @version 1.0.0
 * @since 2026/10/21
 */
@Slf4j
@Service
public class ProductIndexService {

    /**
     * Elasticsearch 中的商品索引名
     */
    public static final String INDEX_NAME = "mall_product";

    /**
     * 全量同步每页大小
     */
    private static final int SYNC_PAGE_SIZE = 500;

    private final ProductFeignClient productFeignClient;

    private final ElasticsearchClient elasticsearchClient;

    public ProductIndexService(ProductFeignClient productFeignClient, ElasticsearchClient elasticsearchClient) {
        this.productFeignClient = productFeignClient;
        this.elasticsearchClient = elasticsearchClient;
    }

    /**
     * 全量同步商品数据到 Elasticsearch（分页拉取，避免一次性全量装载）
     */
    public void syncProductIndex() throws IOException {

        long page = 1;

        while (true) {
            // 1. 分页查询商品服务
            Result<PageResult<ProductIndexDTO>> result =
                    productFeignClient.listForSearch(page, SYNC_PAGE_SIZE);

            if (result == null || result.getData() == null) {
                throw new IllegalStateException("查询商品索引数据失败");
            }

            List<ProductIndexDTO> productList = result.getData().getRecords();

            if (productList.isEmpty()) {
                return;
            }

            // 2. 批量写入 Elasticsearch
            bulkIndex(productList);

            // 3. 到达最后一页则结束
            long total = result.getData().getTotal();
            long pages = (total + SYNC_PAGE_SIZE - 1) / SYNC_PAGE_SIZE;
            if (page >= pages) {
                return;
            }
            page++;
        }
    }

    /**
     * 增量更新单个商品的索引（新增/更新/上下架/库存变化）
     *
     * @param spuId 商品 SPU ID
     */
    public void upsertProductIndex(Long spuId) throws IOException {

        Result<ProductIndexDTO> result = productFeignClient.getProductIndex(spuId);

        // 商品已不存在（被删除）时，兜底删除索引
        if (result == null || result.getData() == null) {
            deleteProductIndex(spuId);
            return;
        }

        ProductDocument document = new ProductDocument();
        BeanUtil.copyProperties(result.getData(), document);

        elasticsearchClient.index(idx -> idx
                .index(INDEX_NAME)
                .id(String.valueOf(document.getId()))
                .document(document)
        );
    }

    /**
     * 删除单个商品的索引
     *
     * @param spuId 商品 SPU ID
     */
    public void deleteProductIndex(Long spuId) throws IOException {

        try {
            elasticsearchClient.delete(del -> del
                    .index(INDEX_NAME)
                    .id(String.valueOf(spuId))
            );
        }  catch (ElasticsearchException e) {
            // 索引中不存在该商品，属于正常情况，忽略即可
            if (e.status() == 404) {
                log.debug("商品索引不存在，跳过删除 spuId={}", spuId);
                return;
            }
            throw e;
            }
    }

    /**
     * 批量写入 Elasticsearch
     */
    private void bulkIndex(List<ProductIndexDTO> productList) throws IOException {

        List<BulkOperation> operations = productList.stream()
                .map(dto -> {
                    ProductDocument document = new ProductDocument();

                    BeanUtil.copyProperties(dto, document);

                    return BulkOperation.of(op -> op
                            .index(idx -> idx
                                    .index(INDEX_NAME)
                                    .id(String.valueOf(document.getId()))
                                    .document(document)
                            )
                    );
                })
                .toList();

        BulkResponse response = elasticsearchClient.bulk(
                BulkRequest.of(request -> request.operations(operations))
        );

        if (response.errors()) {
            throw new IllegalStateException("部分商品写入 Elasticsearch 失败");
        }
    }
}