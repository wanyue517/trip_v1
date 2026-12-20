package com.qinglv.trip.collaboration.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

@Data
@TableName("trip_vote_session")
public class TripVoteSession {
    @TableId(type = IdType.INPUT)
    private Long id;
    private String token;
    private Long tripId;
    private String cityNodeKey;
    private String cityName;
    private Long ownerId;
    private String title;
    private Instant expiresAt;
    private Instant createdAt;
}
