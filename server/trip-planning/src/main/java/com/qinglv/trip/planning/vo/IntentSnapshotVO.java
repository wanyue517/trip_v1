package com.qinglv.trip.planning.vo;

import com.qinglv.trip.planning.domain.model.TravelIntent;
import lombok.Builder;
import lombok.Data;

import java.time.Instant;

@Data
@Builder
public class IntentSnapshotVO {
    private String intentId;
    private String conversationId;
    private int versionNo;
    private TravelIntent intent;
    private boolean readyToPlan;
    private Instant createdAt;
}
