package com.qinglv.trip.auth.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

@Data
@TableName("auth_session")
public class AuthSession {
    @TableId(type = IdType.INPUT)
    private Long id;
    private Long userId;
    private String refreshHash;
    private String familyId;
    private Instant expiresAt;
    private Instant revokedAt;
    private Instant createdAt;
}
