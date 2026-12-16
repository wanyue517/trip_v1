package com.qinglv.trip.planning.domain.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("kb_classic_route")
public class KbClassicRoute {
    @TableId
    private Long id;
    private String routeCode;
    private String title;
    private String originCity;
    private String regionTag;
    private String transportMode;
    private Integer minDays;
    private Integer maxDays;
    private Boolean roundTrip;
    private String nodesJson;
    private String summary;
    private Integer popularity;
    private Boolean enabled;
    private Instant createdAt;
    private Instant updatedAt;
}
