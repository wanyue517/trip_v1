package com.qinglv.trip.itinerary.vo;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class PoiImportBatchVO {
    private String id;
    private String batchNo;
    private String format;
    private String fileName;
    private String mergeMode;
    private String status;
    private int totalRows;
    private int insertedCount;
    private int updatedCount;
    private int skippedCount;
    private int failedCount;
    private String createdAt;
    private String rolledBackAt;
}
