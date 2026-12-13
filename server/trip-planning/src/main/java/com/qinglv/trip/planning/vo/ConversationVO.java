package com.qinglv.trip.planning.vo;

import lombok.Builder;
import lombok.Data;

import java.time.Instant;

@Data
@Builder
public class ConversationVO {
    private String conversationId;
    private String title;
    private String routePreview;
    private Instant updatedAt;
}
