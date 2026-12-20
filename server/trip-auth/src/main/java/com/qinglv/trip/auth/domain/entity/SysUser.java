package com.qinglv.trip.auth.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

@Data
@TableName("sys_user")
public class SysUser {
    @TableId(type = IdType.INPUT)
    private Long id;
    private String username;
    private String passwordHash;
    private String displayName;
    private String avatarUrl;
    private String coverUrl;
    private String bio;
    private String departureHabit; // EARLY (08:00), STANDARD (09:00), LATE (10:30)
    private String status;
    private String role; // USER, ADMIN
    private Instant createdAt;
    private Instant updatedAt;
}
