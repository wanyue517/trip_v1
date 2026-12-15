package com.qinglv.trip.memory.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

@Data
@TableName("checkin_record")
public class CheckinRecord {
    @TableId(type = IdType.INPUT)
    private Long id;
    private Long tripId;
    private Long ownerId;
    private String nodeKey;
    private String cityCode;
    private String cityName;
    private Long planItemId;
    private String placeName;
    private String status; // PENDING_CONFIRMATION, CONFIRMED, REVOKED
    private String source; // AUTO_VISIT, MANUAL_ADD, FOREGROUND_GPS, MANUAL
    private Integer dwellMinutes;
    private Double latitude;
    private Double longitude;
    private Double accuracyM;
    private String note;
    private Instant arrivedAt;
    private Instant confirmedAt;
    private Instant createdAt;
}
