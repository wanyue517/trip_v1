package com.qinglv.trip.auth.convert;

import com.fasterxml.jackson.core.type.TypeReference;
import com.qinglv.trip.auth.domain.entity.SysUser;
import com.qinglv.trip.auth.domain.entity.UserPreference;
import com.qinglv.trip.auth.vo.UserPreferenceVO;
import com.qinglv.trip.auth.vo.UserProfileVO;
import com.qinglv.trip.common.util.JsonCodec;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;

@Component
@RequiredArgsConstructor
public class UserConvert {
    private final JsonCodec jsonCodec;

    public UserPreferenceVO toPreferenceVO(UserPreference pref) {
        if (pref == null) {
            return UserPreferenceVO.builder()
                    .homeCity("武汉")
                    .budgetPref("MODERATE")
                    .transportPref("RAIL_FIRST")
                    .pacePref("RELAXED")
                    .schedulePreset("STANDARD")
                    .dailyStartTime("09:00")
                    .dailyEndTime("21:30")
                    .cityTransitPref("AUTO")
                    .interests(List.of("美食", "自然"))
                    .build();
        }
        List<String> interests = pref.getInterestsJson() == null || pref.getInterestsJson().isBlank()
                ? Collections.emptyList()
                : jsonCodec.fromJson(pref.getInterestsJson(), new TypeReference<>() {});
        return UserPreferenceVO.builder()
                .homeCity(pref.getHomeCity())
                .budgetPref(pref.getBudgetPref())
                .transportPref(pref.getTransportPref())
                .pacePref(pref.getPacePref())
                .schedulePreset(pref.getSchedulePreset() != null ? pref.getSchedulePreset() : "STANDARD")
                .dailyStartTime(pref.getDailyStartTime() != null ? pref.getDailyStartTime() : "09:00")
                .dailyEndTime(pref.getDailyEndTime() != null ? pref.getDailyEndTime() : "21:30")
                .cityTransitPref(pref.getCityTransitPref() != null ? pref.getCityTransitPref() : "AUTO")
                .interests(interests)
                .build();
    }

    public UserProfileVO toProfileVO(SysUser user, UserPreference pref) {
        return UserProfileVO.builder()
                .userId(String.valueOf(user.getId()))
                .username(user.getUsername())
                .displayName(user.getDisplayName())
                .avatarUrl(user.getAvatarUrl())
                .coverUrl(user.getCoverUrl())
                .bio(user.getBio())
                .departureHabit(user.getDepartureHabit() != null ? user.getDepartureHabit() : "STANDARD")
                .preferences(toPreferenceVO(pref))
                .build();
    }
}
