package com.qinglv.trip.collaboration.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class AddChecklistItemRequest {
    @NotBlank(message = "请输入物品名称")
    private String title;
    private String category; // DOCS, CLOTHES, GEAR, OTHER
}
