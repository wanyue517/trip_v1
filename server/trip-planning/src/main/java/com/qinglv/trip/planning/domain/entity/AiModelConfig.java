package com.qinglv.trip.planning.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.Instant;

@Data
@TableName("sys_ai_model_config")
public class AiModelConfig {
    @TableId(type = IdType.INPUT)
    private Long id;
    private String configName;
    private String provider;
    private String baseUrl;
    private String apiKey;
    private String modelName;
    private Integer timeoutSeconds;
    private BigDecimal temperature;
    private Boolean isActive;
    private String remark;
    private Instant createdAt;
    private Instant updatedAt;
}
