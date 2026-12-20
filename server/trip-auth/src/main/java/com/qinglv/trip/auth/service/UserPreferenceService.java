package com.qinglv.trip.auth.service;

import com.qinglv.trip.auth.convert.UserConvert;
import com.qinglv.trip.auth.domain.entity.SysUser;
import com.qinglv.trip.auth.domain.entity.UserPreference;
import com.qinglv.trip.auth.dto.UpdatePreferenceRequest;
import com.qinglv.trip.auth.dto.UpdateProfileRequest;
import com.qinglv.trip.auth.mapper.SysUserMapper;
import com.qinglv.trip.auth.mapper.UserPreferenceMapper;
import com.qinglv.trip.auth.vo.UserPreferenceVO;
import com.qinglv.trip.auth.vo.UserProfileVO;
import com.qinglv.trip.common.error.BizException;
import com.qinglv.trip.common.error.ErrorCode;
import com.qinglv.trip.common.util.JsonCodec;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
@RequiredArgsConstructor
public class UserPreferenceService {

    private final SysUserMapper userMapper;
    private final UserPreferenceMapper preferenceMapper;
    private final UserConvert userConvert;
    private final JsonCodec jsonCodec;

    public UserProfileVO getProfile(Long userId) {
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "用户不存在");
        }
        UserPreference pref = preferenceMapper.selectById(userId);
        return userConvert.toProfileVO(user, pref);
    }

    @Transactional
    public UserPreferenceVO updatePreference(Long userId, UpdatePreferenceRequest request) {
        UserPreference pref = preferenceMapper.selectById(userId);
        boolean isNew = pref == null;
        if (isNew) {
            pref = new UserPreference();
            pref.setUserId(userId);
        }
        if (request.getHomeCity() != null) {
            pref.setHomeCity(request.getHomeCity());
        }
        if (request.getBudgetPref() != null) {
            pref.setBudgetPref(request.getBudgetPref());
        }
        if (request.getTransportPref() != null) {
            pref.setTransportPref(request.getTransportPref());
        }
        if (request.getPacePref() != null) {
            pref.setPacePref(request.getPacePref());
        }
        applyDailySchedule(pref, request);
        if (request.getInterests() != null) {
            pref.setInterestsJson(jsonCodec.toJson(request.getInterests()));
        }
        pref.setUpdatedAt(Instant.now());
        if (isNew) {
            preferenceMapper.insert(pref);
        } else {
            preferenceMapper.updateById(pref);
        }
        return userConvert.toPreferenceVO(pref);
    }

    private void applyDailySchedule(UserPreference pref, UpdatePreferenceRequest request) {
        String preset = request.getSchedulePreset() != null ? request.getSchedulePreset().trim().toUpperCase() : null;
        if (preset != null) {
            switch (preset) {
                case "EARLY", "EARLY_BIRD" -> {
                    pref.setSchedulePreset("EARLY_BIRD");
                    pref.setDailyStartTime("08:00");
                    pref.setDailyEndTime("21:00");
                    return;
                }
                case "STANDARD" -> {
                    pref.setSchedulePreset("STANDARD");
                    pref.setDailyStartTime("09:00");
                    pref.setDailyEndTime("21:30");
                    return;
                }
                case "LATE", "LATE_OWL" -> {
                    pref.setSchedulePreset("LATE_OWL");
                    pref.setDailyStartTime("10:30");
                    pref.setDailyEndTime("22:30");
                    return;
                }
                case "RELAXED_DAY" -> {
                    pref.setSchedulePreset("RELAXED_DAY");
                    pref.setDailyStartTime("09:30");
                    pref.setDailyEndTime("20:00");
                    return;
                }
                case "CUSTOM" -> pref.setSchedulePreset("CUSTOM");
                default -> {
                    // ignore unknown preset
                }
            }
        }
        boolean customClockUpdated = false;
        if (isValidClock(request.getDailyStartTime())) {
            pref.setDailyStartTime(request.getDailyStartTime().trim());
            customClockUpdated = true;
        } else if (pref.getDailyStartTime() == null) {
            pref.setDailyStartTime("09:00");
        }
        if (isValidClock(request.getDailyEndTime())) {
            pref.setDailyEndTime(request.getDailyEndTime().trim());
            customClockUpdated = true;
        } else if (pref.getDailyEndTime() == null) {
            pref.setDailyEndTime("21:30");
        }
        if (customClockUpdated && preset == null) {
            pref.setSchedulePreset("CUSTOM");
        } else if (pref.getSchedulePreset() == null) {
            pref.setSchedulePreset("STANDARD");
        }
    }

    private boolean isValidClock(String clock) {
        if (clock == null) return false;
        String trimmed = clock.trim();
        if (!trimmed.matches("^\\d{2}:\\d{2}$")) return false;
        int hh = Integer.parseInt(trimmed.substring(0, 2));
        int mm = Integer.parseInt(trimmed.substring(3, 5));
        return hh >= 6 && hh <= 23 && mm >= 0 && mm < 60;
    }

    @Transactional
    public UserPreferenceVO recordTransitSignal(Long userId, String rawMode) {
        String mode = rawMode == null ? "" : rawMode.trim().toUpperCase();
        UserPreference pref = preferenceMapper.selectById(userId);
        boolean isNew = pref == null;
        if (isNew) {
            pref = new UserPreference();
            pref.setUserId(userId);
            pref.setBudgetPref("MODERATE");
            pref.setTransportPref("RAIL_FIRST");
            pref.setPacePref("MODERATE");
            pref.setSchedulePreset("STANDARD");
            pref.setDailyStartTime("09:00");
            pref.setDailyEndTime("21:30");
        }
        double decay = 0.85;
        double tScore = (pref.getTransitScoreTransit() != null ? pref.getTransitScoreTransit() : 0.0) * decay;
        double dScore = (pref.getTransitScoreDrive() != null ? pref.getTransitScoreDrive() : 0.0) * decay;
        if ("TRANSIT".equals(mode) || "SUBWAY".equals(mode) || "BUS".equals(mode)) {
            tScore += 1.0;
        } else if ("DRIVE".equals(mode) || "TAXI".equals(mode) || "CAR".equals(mode)) {
            dScore += 1.0;
        }
        pref.setTransitScoreTransit(tScore);
        pref.setTransitScoreDrive(dScore);
        if (tScore + dScore >= 1.5) {
            if (tScore >= dScore + 0.4) {
                pref.setCityTransitPref("TRANSIT");
            } else if (dScore >= tScore + 0.4) {
                pref.setCityTransitPref("DRIVE");
            } else {
                pref.setCityTransitPref("AUTO");
            }
        } else if (pref.getCityTransitPref() == null) {
            pref.setCityTransitPref("AUTO");
        }
        pref.setUpdatedAt(Instant.now());
        if (isNew) {
            preferenceMapper.insert(pref);
        } else {
            preferenceMapper.updateById(pref);
        }
        return userConvert.toPreferenceVO(pref);
    }

    @Transactional
    public UserProfileVO updateProfile(Long userId, UpdateProfileRequest request) {
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "用户不存在");
        }
        if (request.getDisplayName() != null) {
            String trimmed = request.getDisplayName().trim();
            if (!trimmed.isEmpty()) {
                user.setDisplayName(trimmed.length() > 32 ? trimmed.substring(0, 32) : trimmed);
            }
        }
        if (request.getAvatarUrl() != null) {
            user.setAvatarUrl(request.getAvatarUrl().trim().isEmpty() ? null : request.getAvatarUrl().trim());
        }
        if (request.getCoverUrl() != null) {
            user.setCoverUrl(request.getCoverUrl().trim().isEmpty() ? null : request.getCoverUrl().trim());
        }
        if (request.getBio() != null) {
            String bio = request.getBio().trim();
            user.setBio(bio.isEmpty() ? null : (bio.length() > 120 ? bio.substring(0, 120) : bio));
        }
        if (request.getDepartureHabit() != null) {
            String habit = request.getDepartureHabit().trim().toUpperCase();
            if ("EARLY".equals(habit) || "STANDARD".equals(habit) || "LATE".equals(habit)) {
                user.setDepartureHabit(habit);
            }
        }
        user.setUpdatedAt(Instant.now());
        userMapper.updateById(user);
        UserPreference pref = preferenceMapper.selectById(userId);
        return userConvert.toProfileVO(user, pref);
    }
}
