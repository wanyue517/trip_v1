package com.qinglv.trip.infrastructure.gateway;

import com.qinglv.trip.infrastructure.model.PlaceCandidate;

import java.util.List;
import java.util.Optional;

public interface MapGateway {
    List<PlaceCandidate> searchPlaces(String keyword);

    Optional<PlaceCandidate> findByNameOrCode(String query);

    List<PlaceCandidate> listPopularCities();

    List<PlaceCandidate> findEnRouteCandidates(String fromCity, String toCity, List<String> excludedCities);

    /**
     * Real-time around-me POI search (e.g., Amap /v5/place/around) for fresh long-tail dining/indoor venues.
     * Short-term cached in memory only; never permanently scraped into local DB.
     */
    default List<PlaceCandidate> searchAround(double latitude, double longitude, String types, String keywords, int radiusMeters) {
        return List.of();
    }
}
