package com.qinglv.trip.itinerary.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("hotel_zone")
public class HotelZone {
    @TableId(type = IdType.INPUT)
    private Long id;
    private Long tripVersionId;
    private String nodeKey;
    private String zoneName;
    private String reason;
    private String priceRange;
    private String transitConvenience;
    private Boolean recommended;
}
