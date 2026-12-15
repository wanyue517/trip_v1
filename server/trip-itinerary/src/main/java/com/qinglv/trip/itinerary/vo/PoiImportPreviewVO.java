package com.qinglv.trip.itinerary.vo;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class PoiImportPreviewVO {
    private String format;
    private String fileName;
    private String mergeMode;
    private int totalRows;
    private int insertCount;
    private int updateCount;
    private int skipCount;
    private int conflictCount;
    private int failedCount;
    private List<RowDiffVO> rows;

    @Data
    @Builder
    public static class RowDiffVO {
        private int rowIndex;
        private String action; // INSERT, UPDATE, SKIP, CONFLICT_SUSPECT, FAILED
        private String matchedPoiId;
        private String cityName;
        private String title;
        private String poiType;
        private List<String> changes;
        private List<String> lockedSkips;
        private String message;
    }
}
