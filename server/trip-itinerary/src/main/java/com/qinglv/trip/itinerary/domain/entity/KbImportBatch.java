package com.qinglv.trip.itinerary.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

@Data
@TableName("kb_import_batch")
public class KbImportBatch {
    @TableId(type = IdType.INPUT)
    private Long id;
    private String batchNo;
    private String format;     // JSON, EXCEL, CSV
    private String fileName;
    private String mergeMode;  // PATCH, SYNC
    private Long operatorId;
    private String status;     // COMMITTED, ROLLED_BACK
    private Integer totalRows;
    private Integer insertedCount;
    private Integer updatedCount;
    private Integer skippedCount;
    private Integer failedCount;
    private String summaryJson;
    private Instant createdAt;
    private Instant rolledBackAt;
}
