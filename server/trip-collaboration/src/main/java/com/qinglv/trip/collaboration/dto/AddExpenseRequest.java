package com.qinglv.trip.collaboration.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class AddExpenseRequest {
    @NotBlank(message = "请输入支出项目")
    private String title;
    private String category; // TRANSPORT, HOTEL, FOOD, TICKET, SHOPPING, OTHER
    @NotNull(message = "请输入金额")
    @DecimalMin(value = "0.01", message = "金额须大于 0")
    private BigDecimal amount;
    private String note;
}
