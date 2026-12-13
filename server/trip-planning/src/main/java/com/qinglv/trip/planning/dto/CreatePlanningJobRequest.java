package com.qinglv.trip.planning.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class CreatePlanningJobRequest {
    @NotBlank(message = "缺少意图快照 ID")
    private String intentId;
    private String conversationId;
}
