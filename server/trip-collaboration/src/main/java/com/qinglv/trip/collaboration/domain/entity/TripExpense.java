package com.qinglv.trip.collaboration.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.Instant;

@Data
@TableName("trip_expense")
public class TripExpense {
    @TableId(type = IdType.INPUT)
    private Long id;
    private Long tripId;
    private Long ownerId;
    private String category; // TRANSPORT, HOTEL, FOOD, TICKET, SHOPPING, OTHER
    private String title;
    private BigDecimal amount;
    private String currency;
    private Instant spentAt;
    private String note;
    private Instant createdAt;
}
