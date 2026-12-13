package com.qinglv.trip.planning.vo;

import com.qinglv.trip.planning.domain.model.AgentBlock;
import lombok.Builder;
import lombok.Data;

import java.time.Instant;
import java.util.List;

@Data
@Builder
public class AgentMessageVO {
    private String messageId;
    private String conversationId;
    private String role;
    private String content;
    private List<AgentBlock> blocks;
    private Instant createdAt;
}
