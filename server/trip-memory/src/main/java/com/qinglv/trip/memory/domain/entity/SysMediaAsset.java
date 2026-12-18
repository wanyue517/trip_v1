package com.qinglv.trip.memory.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("sys_media_asset")
public class SysMediaAsset {
    @TableId(type = IdType.INPUT)
    private Long id;
    private Long storageConfigId;
    private String providerType;
    private String bizScope;
    private Long ownerId;
    private String objectKey;
    private String publicUrl;
    /** IMAGE, VIDEO */
    private String mediaType;
    private String mimeType;
    private Long sizeBytes;
    private Integer width;
    private Integer height;
    private Integer durationSec;
    /** PENDING, UPLOADED */
    private String status;
    private Instant createdAt;
}
