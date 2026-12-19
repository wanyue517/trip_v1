package com.qinglv.trip.auth.dto;

import lombok.Data;

@Data
public class UpdateProfileRequest {
    private String displayName;
    private String avatarUrl;
    private String coverUrl;
    private String bio;
    private String departureHabit;
}
