package com.qinglv.trip.planning.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

@Data
@TableName("kb_tag_dict")
public class KbTagDict {
    @TableId(type = IdType.INPUT)
    private Long id;
    private String tagCode;
    private String tagName;
    private String category;
    private Boolean isDynamic;
    private String synonymsJson;
    private Boolean enabled;
    private Instant createdAt;
}
