package com.qinglv.trip.planning.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

@Data
@TableName("ai_skill_config")
public class AiSkillConfig {
    @TableId(type = IdType.INPUT)
    private String skillId;
    private String displayName;
    private String category;
    private Boolean enabled;
    private Integer priority;
    private Instant updatedAt;
}
