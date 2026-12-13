package com.qinglv.trip.memory.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

@Data
@TableName("travel_photo")
public class TravelPhoto {
    @TableId(type = IdType.INPUT)
    private Long id;
    private Long tripId;
    private Long ownerId;
    private Long checkinId;
    private String cityName;
    private String fileUrl;
    private String thumbnailUrl;
    private String caption;
    private Instant takenAt;
    private Double latitude;
    private Double longitude;
    private Instant createdAt;
}
