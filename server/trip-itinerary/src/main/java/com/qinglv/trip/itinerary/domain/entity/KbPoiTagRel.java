package com.qinglv.trip.itinerary.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Data
@TableName("kb_poi_tag_rel")
public class KbPoiTagRel {
    @TableId(type = IdType.INPUT)
    private Long id;
    private Long poiId;
    private Long tagId;
    private BigDecimal baseWeight;
    private LocalDate validFrom;
    private LocalDate validUntil;
    private Instant lastRefreshedAt;
    private String source;         // SEED, ADMIN, IMPORT, AUTO
    private Boolean lockedByAdmin;
    private String note;
    private Instant createdAt;
    private Instant updatedAt;
}
