package com.qinglv.trip.collaboration.vo;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class ChecklistItemVO {
    private String itemId;
    private String tripId;
    private String category;
    private String title;
    private boolean checked;
    private int sortOrder;
}
