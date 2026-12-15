package com.qinglv.trip.itinerary.vo;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class TripConflictVO {
    private boolean hasConflict;
    private String conflictType; // ACTIVE_TRIP | DATE_OVERLAP | NONE
    private String conflictTripId;
    private String conflictTripTitle;
    private String conflictTripState;
    private String conflictStartDate;
    private String conflictEndDate;
    private String message;
}
