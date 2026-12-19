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
    /** CITY or SCENIC_ANCHOR */
    private String nodeType;
    /** Structured prefecture-level parent city name (eliminates string bracket parsing) */
    private String parentCityName;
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
    private String startPointName;
    private Double startPointLat;
    private Double startPointLng;

    public String resolvedStartPointName() {
        if (startPointName != null && !startPointName.isBlank()) return startPointName.trim();
        if (customHotelName != null && !customHotelName.isBlank()) return customHotelName.trim();
        return null;
    }

    public Double resolvedStartPointLat() {
        return startPointLat != null ? startPointLat : customHotelLat;
    }

    public Double resolvedStartPointLng() {
        return startPointLng != null ? startPointLng : customHotelLng;
    }

    public String resolvedParentCity() {
        if (parentCityName != null && !parentCityName.isBlank()) {
            return parentCityName.trim();
        }
        return displayName == null ? "" : displayName.trim();
    }

    public boolean isScenicAnchor() {
        return "SCENIC_ANCHOR".equalsIgnoreCase(nodeType);
    }
}
