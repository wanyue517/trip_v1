package com.qinglv.trip.planning.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class SaveAiModelConfigRequest {
    @NotBlank(message = "请填写配置名称")
    private String configName;
    private String provider;
    @NotBlank(message = "请填写 Base URL")
    private String baseUrl;
    /**
     * Required on create; optional on update (blank keeps existing key).
     */
    private String apiKey;
    @NotBlank(message = "请填写模型名称")
    private String modelName;
    private Integer timeoutSeconds;
    private Double temperature;
    private Boolean activate;
    private String remark;
}
