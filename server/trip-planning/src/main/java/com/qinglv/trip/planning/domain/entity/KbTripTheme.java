package com.qinglv.trip.planning.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

@Data
@TableName("kb_trip_theme")
public class KbTripTheme {
    @TableId(type = IdType.INPUT)
    private Long id;
    private String themeCode;
    private String themeName;
    private String subtitle;
    private Integer minMatchCount;
    private Integer priority;
    private String illustrationUrl;
    private String coverImageUrl;
    private String galleryImagesJson;
    private String accentColor;
    private Boolean enabled;
    private Instant createdAt;
}
