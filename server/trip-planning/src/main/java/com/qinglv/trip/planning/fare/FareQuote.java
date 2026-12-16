package com.qinglv.trip.planning.fare;

import java.math.BigDecimal;

public record FareQuote(
        String fromStation,
        String toStation,
        int durationMinutes,
        BigDecimal priceMin,
        BigDecimal priceMax,
        String sampleServiceNo,
        String provider,
        String verification
) {
}
