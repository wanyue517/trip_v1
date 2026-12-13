package com.qinglv.trip.planning.dto;

import lombok.Data;

@Data
public class CreateConversationRequest {
    private String title;
    private String initialPrompt;
}
