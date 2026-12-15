package com.qinglv.trip.planning.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.Instant;

@Data
@TableName("kb_tag_dict")
public class KbTagDict {
    @TableId(type = IdType.INPUT)
    private Long id;
    private String tagCode;
    private String tagName;
    private String category;
    private String scope;              // CITY, POI, BOTH
    private String polarity;           // POSITIVE, NEUTRAL, NEGATIVE_SOFT, HARD_BLOCK
    private BigDecimal defaultScoreDelta;
    private Integer decayHalfLifeDays; // nullable: no decay if null
    private String badgeColor;         // emerald, sky, amber, rose, slate
    private Boolean isDynamic;
    private String synonymsJson;
    private String contextRulesJson;   // JSON array of ContextRule
    private Boolean enabled;
    private Instant createdAt;
}
