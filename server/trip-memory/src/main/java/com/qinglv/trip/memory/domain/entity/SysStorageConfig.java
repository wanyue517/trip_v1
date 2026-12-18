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
@TableName("sys_storage_config")
public class SysStorageConfig {
    @TableId(type = IdType.INPUT)
    private Long id;
    private String configName;
    /** LOCAL_DISK, S3_COMPATIBLE */
    private String providerType;
    private String endpoint;
    private String region;
    private String bucket;
    private String accessKey;
    private String secretKey;
    private String publicBaseUrl;
    private String pathPrefix;
    private String localRootDir;
    private Boolean directUploadEnabled;
    private Integer maxImageMb;
    private Integer maxVideoMb;
    private Integer maxVideoSec;
    private Boolean isActive;
    private Instant createdAt;
    private Instant updatedAt;
}
