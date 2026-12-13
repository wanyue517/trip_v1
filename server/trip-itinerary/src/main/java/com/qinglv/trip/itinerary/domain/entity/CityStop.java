package com.qinglv.trip.itinerary.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("city_stop")
public class CityStop {
    @TableId(type = IdType.INPUT)
    private Long id;
    private Long tripVersionId;
    private String nodeKey;
    private Integer seq;
    private String cityCode;
    private String displayName;
    private String province;
    private String role;
    private String source;
    private Boolean required;
    private Integer stayNights;
    private Double latitude;
    private Double longitude;
    private String crs;
    private String highlightsJson;
    private String customHotelName;
    private Double customHotelLat;
    private Double customHotelLng;
}
