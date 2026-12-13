package com.qinglv.trip.collaboration.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

@Data
@TableName("trip_share_member")
public class TripShareMember {
    @TableId(type = IdType.INPUT)
    private Long id;
    private Long tripId;
    private Long ownerId;
    private Long memberUserId;
    private String memberName;
    private String role; // VIEWER, EDITOR
    private String inviteToken;
    private Instant joinedAt;
    private Instant createdAt;
}
