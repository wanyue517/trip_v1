package com.qinglv.trip.planning.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

/**
 * Single authoritative City Master entity (kb_city_profile).
 * All city-scoped knowledge tables (hubs, POIs/guides, cost profiles, dynamic advisories, feedback)
 * reference this master record via city_id.
 */
@Data
@TableName("kb_city_profile")
public class KbCityProfile {
    @TableId(type = IdType.INPUT)
    private Long id;
    private String cityCode;
    private String cityName;
    private String province;
    private String region;
    private String adcode;
    private Double latitude;
    private Double longitude;
    private String cityTier;
    private Integer popularScore;
    private String seasonScoresJson;
    private String crowdLevel;
    private Integer recommendedDaysMin;
    private Integer recommendedDaysMax;
    private String tagsJson;
    private String intro;
    private String coverImageUrl;
    private String galleryImagesJson;
    private String illustrationUrl;
    private String stampIconKey;
    private String themeColorHex;
    private Boolean enabled;
    private Instant updatedAt;
}
