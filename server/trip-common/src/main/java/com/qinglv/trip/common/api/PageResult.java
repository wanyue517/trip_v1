package com.qinglv.trip.common.api;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class PageResult<T> {
    private List<T> list;
    private long total;
    private String nextCursor;

    public static <T> PageResult<T> of(List<T> list, long total) {
        return new PageResult<>(list, total, null);
    }

    public static <T> PageResult<T> ofCursor(List<T> list, String nextCursor) {
        return new PageResult<>(list, list.size(), nextCursor);
    }
}
