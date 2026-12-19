package com.qinglv.trip.auth.dto;

import lombok.Data;

import java.util.List;

@Data
public class UpdatePreferenceRequest {
    private String homeCity;
    private String budgetPref;
    private String transportPref;
    private String pacePref;
    private String schedulePreset;
    private String dailyStartTime;
    private String dailyEndTime;
    private List<String> interests;
}
