package com.qinglv.trip.itinerary.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("plan_item")
public class PlanItem {
    @TableId(type = IdType.INPUT)
    private Long id;
    private Long dayPlanId;
    private String itemKey;
    private Integer seq;
    private String type; // SPOT, FOOD, REST, HOTEL
    private String poiType; // SCENIC, CULTURE, LANDMARK, PARK, DISTRICT, EXPERIENCE, FOOD_LANDMARK, ANCHOR
    private String title;
    private String placeRef;
    private String startsAt;
    private String endsAt;
    private Integer durationMin;
    private String ticketInfo;
    private String openHoursStatus;
    private String notes;
    private String tagsJson; // JSON array of display tag badges: [{"code","label","color","polarity"}]
    private Double latitude;
    private Double longitude;
    private Boolean locked;
    private Boolean optionalItem;
    private String roleTier;        // CORE, NEARBY_ALT, WISHLIST
    private String sourceType;      // SYSTEM, USER_PICK, WISHLIST
    private String constraintJson;  // JSON snapshot of ItemConstraintVO
    private String status;          // PENDING, VISITED, SKIPPED, POSTPONED
    private java.time.Instant visitedAt;
    private String visitSource;     // MANUAL, AUTO_GEOFENCE, MOMENT, CHECKIN
    private Integer postponedToDay;
}
