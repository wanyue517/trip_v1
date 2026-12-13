package com.qinglv.trip.auth.controller;

import com.qinglv.trip.auth.dto.LoginRequest;
import com.qinglv.trip.auth.dto.RefreshTokenRequest;
import com.qinglv.trip.auth.dto.RegisterRequest;
import com.qinglv.trip.auth.service.AuthService;
import com.qinglv.trip.auth.vo.AuthTokenVO;
import com.qinglv.trip.common.api.R;
import com.qinglv.trip.common.security.SecurityContextHelper;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @PostMapping("/register")
    public R<AuthTokenVO> register(@Valid @RequestBody RegisterRequest request) {
        return R.ok(authService.register(request));
    }

    @PostMapping("/login")
    public R<AuthTokenVO> login(@Valid @RequestBody LoginRequest request) {
        return R.ok(authService.login(request));
    }

    @PostMapping("/token/refresh")
    public R<AuthTokenVO> refresh(@Valid @RequestBody RefreshTokenRequest request) {
        return R.ok(authService.refresh(request));
    }

    @PostMapping("/logout")
    public R<Void> logout() {
        authService.logout(SecurityContextHelper.requireCurrentUserId());
        return R.ok();
    }
}
