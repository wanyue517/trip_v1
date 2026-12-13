package com.qinglv.trip.planning.domain.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BudgetBreakdown {
    private String currency;
    private String scope;
    private BigDecimal transportMin;
    private BigDecimal transportMax;
    private BigDecimal hotelMin;
    private BigDecimal hotelMax;
    private BigDecimal foodAndTicketMin;
    private BigDecimal foodAndTicketMax;
    private BigDecimal totalMin;
    private BigDecimal totalMax;
    private boolean complete;
}
