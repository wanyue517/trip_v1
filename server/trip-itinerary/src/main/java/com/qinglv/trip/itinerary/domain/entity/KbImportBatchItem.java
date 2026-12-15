package com.qinglv.trip.itinerary.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("kb_import_batch_item")
public class KbImportBatchItem {
    @TableId(type = IdType.INPUT)
    private Long id;
    private Long batchId;
    private Integer rowIndex;
    private String action; // INSERT, UPDATE, SKIP, FAILED
    private Long poiId;
    private String cityName;
    private String poiTitle;
    private String beforeSnapshotJson;
    private String afterSnapshotJson;
    private String message;
}
