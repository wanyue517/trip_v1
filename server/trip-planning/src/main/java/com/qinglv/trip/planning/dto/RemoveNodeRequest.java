package com.qinglv.trip.planning.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class RemoveNodeRequest {
    @NotBlank(message = "缺少要移除的节点标识")
    private String nodeKey;
}
