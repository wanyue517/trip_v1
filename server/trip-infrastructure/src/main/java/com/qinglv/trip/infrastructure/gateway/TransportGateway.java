package com.qinglv.trip.infrastructure.gateway;

import com.qinglv.trip.infrastructure.model.TransportOption;

import java.util.List;

public interface TransportGateway {
    List<TransportOption> queryOptions(String fromCity, String toCity, List<String> forbiddenModes);
}
