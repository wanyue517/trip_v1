package com.qinglv.trip.itinerary.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

@Data
@TableName("user_wishlist_item")
public class UserWishlistItem {
    @TableId(type = IdType.INPUT)
    private Long id;
    private Long ownerId;
    private Long cityId;
    private String cityName;
    private String title;
    private String category;        // SPOT, FOOD, CAFE, PHOTO, SHOP
    private String address;
    private Double latitude;
    private Double longitude;
    private String sourcePlatform;  // XHS, DOUYIN, WECHAT, MANUAL
    private String sourceExcerpt;
    private Long matchedKbPoiId;
    private String status;          // SAVED, PLANNED, VISITED
    private Instant createdAt;
    private Instant updatedAt;
}
