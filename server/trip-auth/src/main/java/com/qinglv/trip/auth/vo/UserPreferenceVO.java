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
    private List<String> interests;
}
