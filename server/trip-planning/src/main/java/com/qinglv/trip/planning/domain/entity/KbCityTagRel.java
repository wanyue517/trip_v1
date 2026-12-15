package com.qinglv.trip.planning.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.Instant;

@Data
@TableName("kb_city_tag_rel")
public class KbCityTagRel {
    @TableId(type = IdType.INPUT)
    private Long id;
    private Long cityId;
    private Long tagId;
    private BigDecimal baseWeight;
    private BigDecimal dynamicScore;
    private Integer acceptCount;
    private Integer skipCount;
    private String source;
    private Instant updatedAt;
}
