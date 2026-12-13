package com.qinglv.trip.collaboration.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

@Data
@TableName("trip_checklist_item")
public class TripChecklistItem {
    @TableId(type = IdType.INPUT)
    private Long id;
    private Long tripId;
    private String category; // DOCS, CLOTHES, GEAR, OTHER
    private String title;
    private Boolean checked;
    private Integer sortOrder;
    private Instant createdAt;
}
