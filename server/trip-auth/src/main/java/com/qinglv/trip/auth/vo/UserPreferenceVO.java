package com.qinglv.trip.auth.vo;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class UserPreferenceVO {
    private String homeCity;
    private String budgetPref;
    private String transportPref;
    private String pacePref;
    private String schedulePreset;
    private String dailyStartTime;
    private String dailyEndTime;
    private String cityTransitPref;
    private List<String> interests;
}
