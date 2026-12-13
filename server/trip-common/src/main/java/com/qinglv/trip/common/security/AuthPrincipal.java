package com.qinglv.trip.common.security;

public record AuthPrincipal(Long userId, String username, String displayName) {
}
