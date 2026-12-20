package com.qinglv.trip.collaboration.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

@Data
@TableName("trip_vote_record")
public class TripVoteRecord {
    @TableId(type = IdType.INPUT)
    private Long id;
    private Long sessionId;
    private String voterNickname;
    private String itemTitle;
    private String vote; // UP, DOWN, SUGGEST
    private String note;
    private Instant createdAt;
}
