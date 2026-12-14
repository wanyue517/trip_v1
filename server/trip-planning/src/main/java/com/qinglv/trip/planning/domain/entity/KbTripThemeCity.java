package com.qinglv.trip.planning.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("kb_trip_theme_city")
public class KbTripThemeCity {
    @TableId(type = IdType.INPUT)
    private Long id;
    private Long themeId;
    private Long cityId;
}
