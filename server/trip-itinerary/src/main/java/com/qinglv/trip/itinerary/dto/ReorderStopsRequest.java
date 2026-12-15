package com.qinglv.trip.itinerary.dto;

import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

@Data
public class ReorderStopsRequest {
    @NotEmpty(message = "请提供城市节点顺序")
    private List<String> nodeKeys;
}
