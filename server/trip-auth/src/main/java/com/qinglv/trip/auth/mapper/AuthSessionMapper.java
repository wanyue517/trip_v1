package com.qinglv.trip.auth.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.qinglv.trip.auth.domain.entity.AuthSession;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface AuthSessionMapper extends BaseMapper<AuthSession> {
}
