package com.qinglv.trip.itinerary.vo;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class PlanItemVO {
    private String itemId;
    private String itemKey;
    private int seq;
    private String type;
    private String title;
    private String placeRef;
    private String startsAt;
    private String endsAt;
    private int durationMin;
    private String ticketInfo;
    private String openHoursStatus;
    private String notes;
    private Double latitude;
    private Double longitude;
    private boolean locked;
    private boolean optionalItem;
}
