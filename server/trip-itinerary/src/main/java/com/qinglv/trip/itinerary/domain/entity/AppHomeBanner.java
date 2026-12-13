package com.qinglv.trip.itinerary.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

@Data
@TableName("app_home_banner")
public class AppHomeBanner {
    @TableId(type = IdType.INPUT)
    private Long id;
    private String title;
    private String subtitle;
    private String imageUrl;
    private String gradientStart;
    private String gradientEnd;
    private String actionPrompt;
    private Integer sortOrder;
    private Boolean enabled;
    private Instant createdAt;
}
