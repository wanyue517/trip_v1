package com.qinglv.trip.itinerary.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

@Data
public class BatchImportGuideRequest {
    @NotEmpty(message = "导入内容不能为空")
    @Valid
    private List<EntryItem> entries;

    @Data
    public static class EntryItem {
        @NotBlank(message = "缺少城市编码")
        private String cityCode;
        @NotBlank(message = "缺少城市名称")
        private String cityName;
        @NotBlank(message = "缺少分类(SPOT/FOOD/REST/HOTEL_ZONE)")
        private String category;
        @NotBlank(message = "缺少标题")
        private String title;
        private String summary;
        private String priceRange;
        private String transitConvenience;
        private String ticketInfo;
        private String openHoursStatus;
        private Integer durationMin;
        private Double latitude;
        private Double longitude;
        private Boolean recommended;
        private Integer sortOrder;
    }
}
