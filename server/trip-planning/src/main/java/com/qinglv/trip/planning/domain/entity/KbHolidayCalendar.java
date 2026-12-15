package com.qinglv.trip.planning.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;

@Data
@TableName("kb_holiday_calendar")
public class KbHolidayCalendar {
    @TableId(type = IdType.INPUT)
    private Long id;
    private Integer holidayYear;
    private String holidayCode;
    private String holidayName;
    private LocalDate startDate;
    private LocalDate endDate;
    private Integer totalDays;
}
