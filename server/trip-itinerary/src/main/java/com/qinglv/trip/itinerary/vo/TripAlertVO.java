package com.qinglv.trip.itinerary.vo;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class TripAlertVO {
    /** CRITICAL (red: closed conflict), WARNING (orange: advance reservation due), INFO (purple: night lighting / tip) */
    private String severity;
    /** CLOSED_CONFLICT, RESERVATION_DUE, NIGHT_TIP, PITFALL */
    private String alertType;
    /** Crisp 6-18 char alert title */
    private String title;
    /** Optional short detail (e.g. booking channel or tip) */
    private String detail;
    private String nodeKey;
    private String cityName;
    private Integer dayIndex;
    private String itemTitle;
    private Boolean canSwapDay;
}
