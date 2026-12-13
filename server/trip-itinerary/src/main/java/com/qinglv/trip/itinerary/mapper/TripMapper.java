package com.qinglv.trip.itinerary.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.qinglv.trip.itinerary.domain.entity.Trip;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface TripMapper extends BaseMapper<Trip> {
}
