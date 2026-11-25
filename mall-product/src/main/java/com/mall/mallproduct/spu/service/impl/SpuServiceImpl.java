package com.mall.mallproduct.spu.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.mall.common.enums.StatusEnum;
import com.mall.common.exception.BusinessException;
import com.mall.mallproduct.category.entity.Category;
import com.mall.mallproduct.category.service.CategoryService;
import com.mall.common.dto.ProductIndexDTO;
import com.mall.common.dto.PageResult;
import com.mall.mallproduct.mq.ProductIndexMqSender;
import com.mall.mallproduct.product.entity.Brand;
import com.mall.mallproduct.product.service.BrandService;
import com.mall.mallproduct.sku.entity.Sku;
import com.mall.mallproduct.sku.service.SkuService;
import com.mall.mallproduct.spu.dto.SpuDTO;
import com.mall.mallproduct.spu.dto.SpuQueryDTO;
import com.mall.mallproduct.spu.dto.SpuUpdateDTO;
import com.mall.mallproduct.spu.entity.Spu;
import com.mall.mallproduct.spu.mapper.SpuMapper;
import com.mall.mallproduct.spu.service.SpuService;
import com.mall.mallproduct.spu.vo.SpuVO;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * <p>描述: </p>
 * <p>版权: &copy;highxin</p>
 *
 * @author highxin
 * @version 1.0.0
 * @since 2026/9/2
 */
@Service
public class SpuServiceImpl extends ServiceImpl<SpuMapper, Spu> implements SpuService {
    private static final int SKU_QUERY_BATCH_SIZE = 500;

    private final BrandService brandService;
    private final CategoryService categoryService;
    private final SkuService skuService;
    private final ProductIndexMqSender productIndexMqSender;

    public SpuServiceImpl(BrandService brandService, CategoryService categoryService, SkuService skuService, ProductIndexMqSender productIndexMqSender) {
        this.brandService = brandService;
        this.categoryService = categoryService;
        this.skuService = skuService;
        this.productIndexMqSender = productIndexMqSender;
    }

    @Override
    public void saveSpu(SpuDTO spuDTO) {
        // 校验品牌是否存在
        checkBrandAndCategoryExist(spuDTO.getBrandId(), spuDTO.getCategoryId());

        Spu spu = new Spu();
        BeanUtils.copyProperties(spuDTO, spu);
        // 未指定状态时默认下架，避免写入 null
        if (spu.getStatus() == null) {
            spu.setStatus(StatusEnum.SELL_DOWN.getCode());
        }
        save(spu);
        // 同步商品索引
        productIndexMqSender.sendIndexUpsert(spu.getId());
    }

    @Override
    public IPage<SpuVO> pageSpu(Integer page, Integer size, SpuQueryDTO queryDTO) {
        // 1.创建分页
        Page<Spu> SpuPage = new Page<>(page, size);

        LambdaQueryWrapper<Spu> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.like(
                queryDTO.getName() != null,
                Spu::getName,
                queryDTO.getName()
        );
        queryWrapper.eq(
                queryDTO.getBrandId() != null,
                Spu::getBrandId,
                queryDTO.getBrandId()
        );
        queryWrapper.eq(
                queryDTO.getCategoryId() != null,
                Spu::getCategoryId,
                queryDTO.getCategoryId()
        );
        queryWrapper.eq(
                queryDTO.getStatus() != null,
                Spu::getStatus,
                queryDTO.getStatus()
        );
        // 2. 分页查询
        IPage<Spu> result = page(SpuPage, queryWrapper);
        // 3. Entity 转 VO
        return result.convert(spu -> {
            SpuVO spuVO = new SpuVO();
            BeanUtils.copyProperties(spu, spuVO);
            return spuVO;
        });
    }

    @Override
    public SpuVO getSpuDetail(Long id) {
        Spu spu = getById(id);
        if (spu == null) {
            throw new BusinessException("SPU不存在");
        }
        SpuVO spuVO = new SpuVO();
        BeanUtils.copyProperties(spu, spuVO);
        return spuVO;
    }

    @Override
    public void updateSpu(SpuUpdateDTO spuUpdateDTO) {
        Spu spu = getById(spuUpdateDTO.getId());
        if (spu == null) {
            throw new BusinessException("SPUId不存在");
        }
        // 校验品牌和分类是否存在
        checkBrandAndCategoryExist(spuUpdateDTO.getBrandId(), spuUpdateDTO.getCategoryId());

        Integer oldStatus = spu.getStatus();
        BeanUtils.copyProperties(spuUpdateDTO, spu);
        // 未传状态时保持原状态
        if (spuUpdateDTO.getStatus() == null) {
            spu.setStatus(oldStatus);
        }
        updateById(spu);
        // 同步商品索引
        productIndexMqSender.sendIndexUpsert(spu.getId());
    }

    @Override
    public void deleteSpu(Long id) {
        Spu spu = getById(id);
        if (spu == null) {
            throw new BusinessException("SPU不存在");
        }
        removeById(id);
        // 同步删除商品索引
        productIndexMqSender.sendIndexDelete(id);
    }

    /**
     * 校验品牌和分类是否存在
     * @param brandId 品牌ID
     * @param categoryId 分类ID
     */
    private void checkBrandAndCategoryExist(Long brandId, Long categoryId) {
        Brand brand = brandService.getById(brandId);
        if (brand == null) {
            throw new BusinessException("品牌不存在");
        }
        // 校验分类是否存在
        Category category = categoryService.getById(categoryId);
        if (category == null) {
            throw new BusinessException("分类不存在");
        }
    }

    @Override
    public PageResult<ProductIndexDTO> listForSearch(long page, long size) {

        // 1. 分页查询未删除的 SPU（只取索引需要的列）
        LambdaQueryWrapper<Spu> spuWrapper = new LambdaQueryWrapper<>();
        spuWrapper.select(
                        Spu::getId,
                        Spu::getName,
                        Spu::getImage,
                        Spu::getBrandId,
                        Spu::getCategoryId,
                        Spu::getDescription,
                        Spu::getStatus
                )
                .orderByAsc(Spu::getId);
        IPage<Spu> spuPage = page(new Page<>(page, size), spuWrapper);

        List<Spu> spuList = spuPage.getRecords();
        if (spuList.isEmpty()) {
            return PageResult.empty(page, size);
        }

        // 2. 分批查询这些 SPU 对应的上架 SKU，避免一次性 IN 过多
        List<Long> spuIds = spuList.stream()
                .map(Spu::getId)
                .collect(Collectors.toList());
        Map<Long, List<Sku>> skuMap = new HashMap<>();
        for (int from = 0; from < spuIds.size(); from += SKU_QUERY_BATCH_SIZE) {
            List<Long> batch = spuIds.subList(
                    from, Math.min(from + SKU_QUERY_BATCH_SIZE, spuIds.size())
            );
            List<Sku> batchSkus = skuService.list(
                    new LambdaQueryWrapper<Sku>()
                            .select(Sku::getSpuId, Sku::getPrice, Sku::getStock)
                            .in(Sku::getSpuId, batch)
                            .eq(Sku::getStatus, StatusEnum.SELL_UP.getCode())
            );
            for (Sku sku : batchSkus) {
                skuMap.computeIfAbsent(sku.getSpuId(), key -> new ArrayList<>()).add(sku);
            }
        }

        // 3. 将 SPU 和 SKU 汇总成分页的索引数据
        List<ProductIndexDTO> records = spuList.stream()
                .map(spu -> buildIndexDTO(spu, skuMap.getOrDefault(spu.getId(), Collections.emptyList())))
                .collect(Collectors.toList());

        PageResult<ProductIndexDTO> result = new PageResult<>();
        result.setRecords(records);
        result.setTotal(spuPage.getTotal());
        result.setPageNum((int) page);
        result.setPageSize((int) size);
        return result;
    }

    @Override
    public ProductIndexDTO getIndexById(Long id) {
        Spu spu = getById(id);
        if (spu == null) {
            return null;
        }
        List<Sku> skus = skuService.list(
                new LambdaQueryWrapper<Sku>()
                        .select(Sku::getSpuId, Sku::getPrice, Sku::getStock)
                        .eq(Sku::getSpuId, id)
                        .eq(Sku::getStatus, StatusEnum.SELL_UP.getCode())
        );
        return buildIndexDTO(spu, skus);
    }

    /**
     * 将 SPU 及其上架 SKU 汇总成商品索引数据
     */
    private ProductIndexDTO buildIndexDTO(Spu spu, List<Sku> skus) {
        ProductIndexDTO dto = new ProductIndexDTO();
        BeanUtils.copyProperties(spu, dto);

        if (skus.isEmpty()) {
            dto.setTotalStock(0);
            return dto;
        }

        dto.setMinPrice(skus.stream()
                .map(Sku::getPrice)
                .filter(Objects::nonNull)
                .min(BigDecimal::compareTo)
                .orElse(null));

        dto.setMaxPrice(skus.stream()
                .map(Sku::getPrice)
                .filter(Objects::nonNull)
                .max(BigDecimal::compareTo)
                .orElse(null));

        dto.setTotalStock(skus.stream()
                .map(Sku::getStock)
                .filter(Objects::nonNull)
                .mapToInt(Integer::intValue)
                .sum());
        return dto;
    }

}