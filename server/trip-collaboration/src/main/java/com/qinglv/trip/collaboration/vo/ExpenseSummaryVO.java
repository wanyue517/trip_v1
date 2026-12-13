package com.qinglv.trip.collaboration.vo;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

@Data
@Builder
public class ExpenseSummaryVO {
    private BigDecimal totalSpent;
    private BigDecimal budgetMax;
    private Map<String, BigDecimal> byCategory;
    private List<ExpenseItemVO> items;

    @Data
    @Builder
    public static class ExpenseItemVO {
        private String expenseId;
        private String tripId;
        private String category;
        private String title;
        private BigDecimal amount;
        private String currency;
        private String note;
        private Instant spentAt;
    }
}
