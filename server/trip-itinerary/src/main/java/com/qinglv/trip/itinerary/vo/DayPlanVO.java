package com.qinglv.trip.itinerary.vo;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class DayPlanVO {
    private String dayPlanId;
    private int dayIndex;
    private String localDate;
    private String summary;
    private String availableFrom;
    private String availableTo;
    private List<PlanItemVO> items;
}
