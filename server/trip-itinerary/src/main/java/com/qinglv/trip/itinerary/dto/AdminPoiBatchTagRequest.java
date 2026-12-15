package com.qinglv.trip.itinerary.dto;

import lombok.Data;

import java.util.List;

@Data
public class AdminPoiBatchTagRequest {
    private List<Long> poiIds;
    private List<String> addTagCodes;
    private List<String> removeTagCodes;
    private Boolean enabled;
    private Boolean lockByAdmin;
    private String validFrom;
    private String validUntil;
    private String note;
}
