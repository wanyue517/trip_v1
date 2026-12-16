package com.qinglv.trip.planning.fare;

import com.qinglv.trip.planning.routing.TransportMode;

import java.util.Optional;

/**
 * Strategy interface for L1 live fare providers (e.g. commercial Rail/12306 or Flight fare APIs).
 */
public interface FareProvider {

    String providerName();

    boolean supports(TransportMode mode);

    boolean isConfigured();

    Optional<FareQuote> queryLiveFare(String fromCity, String toCity, TransportMode mode, String travelDate);
}
