package com.mall.common.dto;

import lombok.Data;

import java.util.Collections;
import java.util.List;

/**
 * <p>描述: 通用分页结果，用于跨服务（Feign）分页传输 </p>
 * <p>版权: &copy;highxin</p>
 *
 * @author highxin
 * @version 1.0.0
 * @since 2026/11/19
 */
@Data
public class PageResult<T> {

    /**
     * 当前页数据
     */
    private List<T> records;

    /**
     * 总记录数
     */
    private Long total;

    /**
     * 当前页码
     */
    private Integer pageNum;

    /**
     * 每页数量
     */
    private Integer pageSize;

    /**
     * 构造空分页结果
     */
    public static <T> PageResult<T> empty(long page, long size) {
        PageResult<T> result = new PageResult<>();
        result.setRecords(Collections.emptyList());
        result.setTotal(0L);
        result.setPageNum((int) page);
        result.setPageSize((int) size);
        return result;
    }
}