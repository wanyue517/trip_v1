package com.qinglv.trip.collaboration.vo;

import lombok.Builder;
import lombok.Data;

import java.time.Instant;

@Data
@Builder
public class TripShareVO {
    private String shareId;
    private String tripId;
    private String role;
    private String inviteToken;
    private String memberName;
    private boolean joined;
    private Instant joinedAt;
}
