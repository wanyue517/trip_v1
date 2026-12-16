package com.qinglv.trip.planning.automation.entity;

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
@TableName("sys_dict_item")
public class SysDictItem {
    @TableId
    private Long id;
    private String dictType;
    private String itemCode;
    private String itemLabel;
    private String badgeVariant;
    private Integer sortOrder;
    private Boolean enabled;
    private Instant createdAt;
    private Instant updatedAt;
}
