package com.qinglv.trip.infrastructure.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PlaceCandidate {
    private String cityCode;
    private String name;
    private String province;
    private String region;
    private double latitude;
    private double longitude;
    private String crs;
    private String source;
    private List<String> highlights;
    private List<String> tags;
}
