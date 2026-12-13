package com.qinglv.trip.planning.domain.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AgentBlock {
    private String blockId;
    private String blockType;
    private Map<String, Object> payload;
}
