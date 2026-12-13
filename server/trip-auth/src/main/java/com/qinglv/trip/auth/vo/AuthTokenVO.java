package com.qinglv.trip.auth.vo;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class AuthTokenVO {
    private String accessToken;
    private String refreshToken;
    private long expiresInSeconds;
    private UserProfileVO user;
}
