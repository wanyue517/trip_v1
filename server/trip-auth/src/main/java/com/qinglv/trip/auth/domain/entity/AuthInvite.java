package com.qinglv.trip.auth.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

@Data
@TableName("auth_invite")
public class AuthInvite {
    @TableId(type = IdType.INPUT)
    private Long id;
    private String codeHash;
    private Instant expiresAt;
    private Integer maxUses;
    private Integer usedCount;
    private Instant revokedAt;
    private Instant createdAt;
}
