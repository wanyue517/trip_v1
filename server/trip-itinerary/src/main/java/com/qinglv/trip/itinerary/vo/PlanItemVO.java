package com.qinglv.trip.itinerary.vo;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class PlanItemVO {
    private String itemId;
    private String itemKey;
    private int seq;
    private String type;
    private String poiType;
    private String title;
    private String placeRef;
    private String startsAt;
    private String endsAt;
    private int durationMin;
    private String ticketInfo;
    private String openHoursStatus;
    private String notes;
    private List<TagBadgeVO> tags;
    private Double latitude;
    private Double longitude;
    private boolean locked;
    private boolean optionalItem;
    private String roleTier;
    private String sourceType;
    private ItemConstraintVO constraints;
    private String status;
    private String visitedAt;
    private String visitSource;
    private Integer postponedToDay;
    private String imageUrl;

    @Data
    @Builder
    public static class TagBadgeVO {
        private String code;
        private String label;
        private String color;
        private String polarity;
    }

    @Data
    @Builder
    public static class ItemConstraintVO {
        private boolean reservationRequired;
        private Integer bookingLeadDays;
        private String bookingDifficulty;
        private String bookingChannel;
        private String closedWeekdays;
        private boolean closedConflict;
        private String bestTimeSlot;
        private String pitfallWarning;
    }
}
