package com.qinglv.trip.auth.vo;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class UserProfileVO {
    private String userId;
    private String username;
    private String displayName;
    private String avatarUrl;
    private String coverUrl;
    private String bio;
    private String departureHabit;
    private UserPreferenceVO preferences;
}
