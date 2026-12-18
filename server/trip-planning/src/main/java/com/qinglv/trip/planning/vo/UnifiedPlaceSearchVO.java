package com.qinglv.trip.planning.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UnifiedPlaceSearchVO {
    private String query;
    private String source; // DB or AMAP
    private List<ProvinceResult> provinces;
    private List<CityResult> cities;
    private List<PoiResult> pois;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ProvinceResult {
        private String province;
        private int cityCount;
        private List<CityResult> cities;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CityResult {
        private String cityCode;
        private String cityName;
        private String province;
        private String region;
        private Double latitude;
        private Double longitude;
        private Integer popularScore;
        private String intro;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PoiResult {
        private String poiId;
        private String title;
        private String anchorName;
        private String cityName;
        private String province;
        private String category;
        private String poiType;
        private boolean routeAnchor;
        private String selectValue;
        private Double latitude;
        private Double longitude;
    }
}
