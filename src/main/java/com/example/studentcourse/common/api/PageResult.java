package com.example.studentcourse.common.api;

import java.util.List;

/** 通用分页结果。total 为符合筛选条件的总记录数，items 只包含当前页。 */
public record PageResult<T>(
        List<T> items,
        int page,
        int size,
        long total,
        long totalPages
) {
    public PageResult {
        // 固定本页列表结构，元素对象本身仍由调用方管理。
        items = List.copyOf(items);
    }
}
