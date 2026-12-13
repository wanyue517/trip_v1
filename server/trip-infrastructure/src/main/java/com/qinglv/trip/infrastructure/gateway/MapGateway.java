package com.qinglv.trip.infrastructure.gateway;

import com.qinglv.trip.infrastructure.model.PlaceCandidate;

import java.util.List;
import java.util.Optional;

public interface MapGateway {
    List<PlaceCandidate> searchPlaces(String keyword);

    Optional<PlaceCandidate> findByNameOrCode(String query);

    List<PlaceCandidate> listPopularCities();

    List<PlaceCandidate> findEnRouteCandidates(String fromCity, String toCity, List<String> excludedCities);
}
