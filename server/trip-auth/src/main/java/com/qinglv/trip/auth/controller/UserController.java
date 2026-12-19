package com.qinglv.trip.auth.controller;

import com.qinglv.trip.auth.dto.UpdatePreferenceRequest;
import com.qinglv.trip.auth.dto.UpdateProfileRequest;
import com.qinglv.trip.auth.service.UserPreferenceService;
import com.qinglv.trip.auth.vo.UserPreferenceVO;
import com.qinglv.trip.auth.vo.UserProfileVO;
import com.qinglv.trip.common.api.R;
import com.qinglv.trip.common.security.SecurityContextHelper;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
public class UserController {

    private final UserPreferenceService preferenceService;

    @GetMapping("/me")
    public R<UserProfileVO> getMe() {
        return R.ok(preferenceService.getProfile(SecurityContextHelper.requireCurrentUserId()));
    }

    @PatchMapping("/me/preferences")
    public R<UserPreferenceVO> updatePreferences(@RequestBody UpdatePreferenceRequest request) {
        return R.ok(preferenceService.updatePreference(SecurityContextHelper.requireCurrentUserId(), request));
    }

    @PostMapping("/me/preferences/transit-signal")
    public R<UserPreferenceVO> recordTransitSignal(@RequestBody java.util.Map<String, String> body) {
        String mode = body != null ? body.get("mode") : null;
        return R.ok(preferenceService.recordTransitSignal(SecurityContextHelper.requireCurrentUserId(), mode));
    }

    @PatchMapping("/me/profile")
    public R<UserProfileVO> updateProfile(@RequestBody UpdateProfileRequest request) {
        return R.ok(preferenceService.updateProfile(SecurityContextHelper.requireCurrentUserId(), request));
    }
}
