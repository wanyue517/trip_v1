package com.qinglv.trip.collaboration.vo;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class TripVoteSummaryVO {
    private String sessionId;
    private String token;
    private String sharePath;
    private String tripId;
    private String cityNodeKey;
    private String cityName;
    private String title;
    private int totalVoters;
    private List<VoteItemTally> items;
    private List<SuggestionItem> suggestions;

    @Data
    @Builder
    public static class VoteItemTally {
        private String title;
        private String zoneTitle;
        private String roleTier;
        private int upCount;
        private int downCount;
        private List<String> upVoters;
    }

    @Data
    @Builder
    public static class SuggestionItem {
        private String voterNickname;
        private String itemTitle;
        private String note;
    }
}
