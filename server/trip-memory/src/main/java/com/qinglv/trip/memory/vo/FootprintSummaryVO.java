package com.qinglv.trip.memory.vo;

import lombok.Builder;
import lombok.Data;

import java.time.Instant;
import java.util.List;

@Data
@Builder
public class FootprintSummaryVO {
    private int visitedCityCount;
    private int confirmedCheckinCount;
    private int photoCount;
    private List<FootprintCityVO> cities;
    private List<CheckinRecordVO> recentCheckins;
    private List<TravelPhotoVO> recentPhotos;

    @Data
    @Builder
    public static class FootprintCityVO {
        private String cityCode;
        private String cityName;
        private int checkinCount;
        private Double latitude;
        private Double longitude;
        private Instant lastVisitedAt;
    }
}
