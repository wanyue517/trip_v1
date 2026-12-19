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
