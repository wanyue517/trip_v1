package com.qinglv.trip.itinerary.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

@Data
@TableName("trip_version")
public class TripVersion {
    @TableId(type = IdType.INPUT)
    private Long id;
    private Long tripId;
    private Integer versionNo;
    private Integer baseVersionNo;
    private Long actorId;
    private String reason;
    private String snapshotHash;
    private Instant createdAt;
}
